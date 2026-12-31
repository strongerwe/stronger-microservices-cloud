package io.stronger.excel;

import io.stronger.excel.model.ValidationError;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.model.SharedStrings;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.math.BigDecimal;
import java.util.Arrays;

/**
 * 按工作表原始行列坐标解析单元格并校验表头
 *
 * <p>类型：class；源文件：SheetHandler.java</p>
 * <p>创建时间：2026/12/31 15:56</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class SheetHandler<T> extends DefaultHandler {

    private final ExcelSchema<T> schema;
    private final SharedStrings strings;
    private final ImportSession<T> session;
    private final Object[] values;
    private final StringBuilder text = new StringBuilder();

    private boolean sheetData;
    private boolean header;
    private int row;
    private int column;
    private String type;
    private boolean formula;
    private boolean collecting;
    private boolean phonetic;
    private boolean nonBlank;
    private ValidationError problem;

    SheetHandler(final ExcelSchema<T> schema, final SharedStrings strings, final ImportSession<T> session) {
        this.schema = schema;
        this.strings = strings;
        this.session = session;
        values = new Object[schema.columns().size()];
    }

    @Override
    public void startElement(final String uri, final String name, final String qualifiedName,
                             final Attributes attributes) throws SAXException {
        if ("sheetData".equals(name)) {
            sheetData = true;
        } else if (sheetData) {
            switch (name) {
                case "row" -> startRow(attributes.getValue("r"));
                case "c" -> startCell(attributes.getValue("r"), attributes.getValue("t"));
                case "f" -> formula = true;
                case "rPh" -> phonetic = true;
                case "v", "t" -> collecting = !phonetic;
                default -> { }
            }
        }
    }

    private void startRow(final String index) throws SAXException {
        final int next = index == null ? row + 1 : Integer.parseInt(index);
        if (next <= row || (!header && next != 1)) {
            throw new SAXException("行号无效或缺少首行表头");
        }
        if (!session.withinLimit(next)) {
            throw new Stop();
        }
        row = next;
        column = -1;
        nonBlank = false;
        problem = null;
        Arrays.fill(values, null);
    }

    private void startCell(final String address, final String cellType) throws SAXException {
        final CellReference ref = address == null ? null : new CellReference(address);
        final int next = ref == null ? column + 1 : ref.getCol();
        if (next <= column || next >= values.length || (ref != null && ref.getRow() != row - 1)) {
            throw new SAXException("单元格坐标与列定义不匹配");
        }
        column = next;
        type = cellType == null ? "n" : cellType;
        text.setLength(0);
        formula = false;
    }

    @Override
    public void characters(final char[] data, final int start, final int length) throws SAXException {
        if (collecting) {
            if (length > 32_767 - text.length()) {
                throw new SAXException("单元格内容过长");
            }
            text.append(data, start, length);
        }
    }

    @Override
    public void endElement(final String uri, final String name, final String qualifiedName) throws SAXException {
        if (!sheetData) {
            return;
        }
        switch (name) {
            case "sheetData" -> sheetData = false;
            case "rPh" -> phonetic = false;
            case "v", "t" -> collecting = false;
            case "c" -> finishCell();
            case "row" -> finishRow();
            default -> { }
        }
    }

    private void finishCell() {
        final var mapping = schema.columns().get(column);
        if (formula) {
            nonBlank = true;
            if (problem == null) {
                problem = new ValidationError(mapping.name(), "FORMULA", "不支持公式");
            }
            return;
        }
        if (text.isEmpty()) {
            return;
        }
        final boolean isText = "s".equals(type) || "inlineStr".equals(type) || "str".equals(type);
        final String raw = "s".equals(type)
                ? strings.getItemAt(Integer.parseInt(text.toString())).getString() : text.toString();
        if (isText && raw.isEmpty()) {
            return;
        }
        nonBlank |= !isText || !raw.isBlank();
        if (problem != null) {
            return;
        }
        final Class<?> target = row == 1 ? String.class : mapping.type();
        if (isText && target == String.class) {
            values[column] = raw;
        } else if ("b".equals(type) && target == Boolean.class && ("0".equals(raw) || "1".equals(raw))) {
            values[column] = "1".equals(raw);
        } else if ("n".equals(type) && target == Integer.class) {
            try {
                values[column] = new BigDecimal(raw).intValueExact();
            } catch (final NumberFormatException | ArithmeticException invalid) {
                problem = new ValidationError(mapping.name(), "INTEGER", "需要 32 位整数");
            }
        } else {
            problem = new ValidationError(mapping.name(), "TYPE", "单元格类型不匹配");
        }
    }

    private void finishRow() throws SAXException {
        if (row == 1) {
            for (int i = 0; i < values.length; i++) {
                if (!schema.columns().get(i).name().equals(values[i])) {
                    throw new SAXException("表头第 " + (i + 1) + " 列不匹配");
                }
            }
            header = true;
        } else if (nonBlank && !session.accept(row, values, problem)) {
            throw new Stop();
        }
    }

    @Override
    public void endDocument() throws SAXException {
        if (!header) {
            throw new SAXException("缺少表头");
        }
    }

    /**
     * 在读到停止条件时立即终止 SAX 事件循环
     *
     * <p>类型：class；源文件：SheetHandler.java</p>
     * <p>创建时间：2026/12/31 15:56</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    static final class Stop extends SAXException {
    }
}
