package io.stronger.excel;

import io.stronger.excel.model.Dropdown;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.openxml4j.opc.TargetMode;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 约束业务表和可选下拉辅助表的布局，读取时只解析工作簿清单
 *
 * <p>类型：class；源文件：WorkbookLayout.java</p>
 * <p>创建时间：2026/12/31 17:44</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class WorkbookLayout extends DefaultHandler {

    static final String OPTIONS = "_stronger_options";
    private static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private final ExcelSchema<?> schema;
    private final List<String> ids = new ArrayList<>(2);
    private boolean inSheets;

    private WorkbookLayout(final ExcelSchema<?> schema) {
        this.schema = schema;
    }

    static PackagePart businessSheet(final PackagePart workbook, final ExcelSchema<?> schema) throws Exception {
        final var layout = new WorkbookLayout(schema);
        final var xml = XMLHelper.newXMLReader();
        xml.setContentHandler(layout);
        xml.setErrorHandler(layout);
        try (final var input = workbook.getInputStream()) {
            xml.parse(new InputSource(input));
        }
        PackagePart business = null;
        for (final String id : layout.ids) {
            final var relation = workbook.getRelationship(id);
            if (relation == null || relation.getTargetMode() != TargetMode.INTERNAL
                    || !XSSFRelation.WORKSHEET.getRelation().equals(relation.getRelationshipType())) {
                throw new IOException("工作表关系无效");
            }
            final var part = workbook.getRelatedPart(relation);
            if (!XSSFRelation.WORKSHEET.getContentType().equals(part.getContentType()) || part == business) {
                throw new IOException("工作表类型或引用无效");
            }
            if (business == null) {
                business = part;
            }
        }
        if (business == null) {
            throw new IOException("缺少业务工作表");
        }
        return business;
    }

    @Override
    public void startElement(final String uri, final String name, final String qualifiedName,
                             final Attributes attributes) throws SAXException {
        if (!MAIN.equals(uri)) {
            return;
        }
        if ("sheets".equals(name)) {
            inSheets = true;
        } else if (inSheets && "sheet".equals(name)) {
            final String title = attributes.getValue("name");
            final String state = attributes.getValue("state");
            final String id = attributes.getValue(REL, "id");
            final boolean valid = ids.isEmpty()
                    ? schema.sheetName().equals(title) && (state == null || "visible".equals(state))
                    : ids.size() == 1 && schema.hasDropdown() && OPTIONS.equals(title) && "hidden".equals(state);
            if (!valid || id == null || ids.contains(id)) {
                throw new SAXException("工作表数量、顺序、名称或可见性不匹配");
            }
            ids.add(id);
        }
    }

    @Override
    public void endElement(final String uri, final String name, final String qualifiedName) {
        if (MAIN.equals(uri) && "sheets".equals(name)) {
            inSheets = false;
        }
    }

    static void writeOptions(final Workbook book, final Sheet business, final ExcelSchema<?> schema,
                             final int maxRows) {
        final var sources = new LinkedHashMap<String, Dropdown>();
        final var names = new LinkedHashMap<String, String>();
        final var helper = business.getDataValidationHelper();
        final var hidden = book.createSheet(OPTIONS);
        book.setSheetHidden(book.getSheetIndex(hidden), true);
        for (int i = 0; i < schema.columns().size(); i++) {
            final var group = schema.columns().get(i).group();
            if (group == null || group.dropdown() == null) {
                continue;
            }
            final var list = group.dropdown();
            final var previous = sources.putIfAbsent(list.source(), list);
            if (previous == null) {
                final int count = list.options().size();
                if (count == 0 || count > 1_048_576) {
                    throw new IllegalArgumentException("下拉候选数量无效");
                }
                final String col = CellReference.convertNumToColString(sources.size() - 1);
                final var range = book.createName();
                range.setNameName("_stronger_list_" + sources.size());
                range.setRefersToFormula("'" + OPTIONS + "'!$" + col + "$1:$" + col + "$" + count);
                names.put(list.source(), range.getNameName());
            } else if (!previous.equals(list)) {
                throw new IllegalArgumentException("同一下拉来源的候选必须一致");
            }
            final var rule = helper.createFormulaListConstraint(names.get(list.source()));
            final var validation = helper.createValidation(rule, new CellRangeAddressList(1, maxRows, i, i));
            validation.setShowErrorBox(true);
            business.addValidationData(validation);
        }
        // 按行写入不同长度的候选，避免 SXSSF 窗口滑动后回写已经刷出的行。
        final int height = sources.values().stream().mapToInt(d -> d.options().size()).max().orElseThrow();
        for (int i = 0; i < height; i++) {
            final var row = hidden.createRow(i);
            int col = 0;
            for (final var source : sources.values()) {
                if (i < source.options().size()) {
                    row.createCell(col).setCellValue(source.options().get(i));
                }
                col++;
            }
        }
    }
}
