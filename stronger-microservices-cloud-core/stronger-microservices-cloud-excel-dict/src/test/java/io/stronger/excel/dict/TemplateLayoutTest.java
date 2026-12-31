package io.stronger.excel.dict;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.ExcelSchema;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.model.ReadOptions;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static io.stronger.excel.dict.DictSamples.*;
import static io.stronger.excel.dict.DictSource.business;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 独立检查工作簿 XML、辅助表边界和不可信模板的导入行为
 *
 * <p>类型：class；源文件：TemplateLayoutTest.java</p>
 * <p>创建时间：2026/12/31 17:50</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class TemplateLayoutTest {

    @TempDir
    Path directory;

    @Test
    void writesTextAndSharedAbsoluteRangesBeyondTheStreamingWindow() throws Exception {
        final var schema = base()
                .choice("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v)
                .choice("地区", business("area"), r -> r.other, (r, v) -> r.other = v)
                .choice("原渠道", CHANNEL, r -> r.code, (r, v) -> r.state = v).build();
        final var first = new ArrayList<>(CHANNELS);
        final var second = IntStream.rangeClosed(1, 137)
                .mapToObj(i -> new DictOption("0" + i, "地区, [" + i + "]")).toList();
        first.addAll(IntStream.range(0, 201).mapToObj(i -> new DictOption("a" + i, "渠道" + i)).toList());
        final var io = ExcelDictIO.using(types -> Map.of("channel", first, "area", second));
        final var row = new Order("001", "A] [B");
        row.other = "0137";
        for (final int count : List.of(0, 1)) {
            final var data = count == 0 ? write(io, schema) : write(io, schema, row);
            final var xml = documents(data);
            final var book = xml.get("xl/workbook.xml");
            final var business = xml.get("xl/worksheets/sheet1.xml");
            final var options = xml.get("xl/worksheets/sheet2.xml");
            assertEquals(2, book.getElementsByTagNameNS("*", "sheet").getLength());
            assertEquals("订单", node(book, "sheet", 0).getAttribute("name"));
            assertEquals("_stronger_options", node(book, "sheet", 1).getAttribute("name"));
            assertEquals("hidden", node(book, "sheet", 1).getAttribute("state"));
            assertEquals(2, book.getElementsByTagNameNS("*", "definedName").getLength());
            assertEquals(count + 1, business.getElementsByTagNameNS("*", "row").getLength());
            assertEquals(first.size(), options.getElementsByTagNameNS("*", "row").getLength());
            assertEquals(first.size() + second.size(), options.getElementsByTagNameNS("*", "c").getLength());
            assertEquals(0, options.getElementsByTagNameNS("*", "f").getLength());
            assertEquals(0, business.getElementsByTagNameNS("*", "f").getLength());
            assertEquals(3, business.getElementsByTagNameNS("*", "dataValidation").getLength());
            for (int col = 0; col < 3; col++) {
                final String letter = List.of("B", "C", "D").get(col);
                final var validation = node(business, "dataValidation", col);
                assertEquals("list", validation.getAttribute("type"));
                assertEquals(letter + "2:" + letter + "100001", validation.getAttribute("sqref"));
                final var name = node(book, "definedName", col % 2);
                assertEquals(name.getAttribute("name"), node(business, "formula1", col).getTextContent());
                assertEquals(col == 1 ? "'_stronger_options'!$B$1:$B$137" : "'_stronger_options'!$A$1:$A$205",
                        name.getTextContent());
            }
            int cell = 0;
            for (int i = 0; i < first.size(); i++) {
                checkCell(options, cell++, "A" + (i + 1), first.get(i));
                if (i < second.size()) {
                    checkCell(options, cell++, "B" + (i + 1), second.get(i));
                }
            }
            final var saved = new ArrayList<Order>();
            assertEquals(count, read(io, schema, data, saved).acknowledgedRows());
            if (count > 0) {
                assertEquals("A] [B", saved.getFirst().state);
                assertEquals("0137", saved.getFirst().other);
            }
        }
        final var plain = base().label("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v)
                .pair("编码", "展示", CHANNEL, r -> r.code, (r, v) -> r.other = v).build();
        final var xml = documents(write(channels(second), plain));
        assertFalse(xml.containsKey("xl/worksheets/sheet2.xml"));
        assertEquals(0, xml.get("xl/worksheets/sheet1.xml").getElementsByTagNameNS("*", "dataValidation").getLength());
    }

    private static void checkCell(final Document doc, final int index, final String address, final DictOption item) {
        final var cell = node(doc, "c", index);
        assertEquals(address, cell.getAttribute("r"));
        assertEquals("inlineStr", cell.getAttribute("t"));
        assertEquals(item.label() + " [" + item.code() + "]", cell.getTextContent());
    }

    private static Element node(final Document doc, final String name, final int index) {
        return (Element) doc.getElementsByTagNameNS("*", name).item(index);
    }

    private Map<String, Document> documents(final byte[] data) throws Exception {
        final var factory = DocumentBuilderFactory.newNSInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        final var parser = factory.newDocumentBuilder();
        final var documents = new HashMap<String, Document>();
        // 从 ZIP 中央目录读取实际大小，兼容 SXSSF 流式写出的 ZIP64 条目。
        final var file = Files.write(directory.resolve("template.xlsx"), data);
        try (final var zip = new ZipFile(file.toFile())) {
            for (final var entry : zip.stream().toList()) {
                if (entry.getName().endsWith(".xml")) {
                    try (final var input = zip.getInputStream(entry)) {
                        documents.put(entry.getName(), parser.parse(input));
                    }
                }
            }
        }
        return documents;
    }

    @Test
    void rejectsIllegalLayoutsBeforeEvenOneRowIsDelivered() throws IOException {
        final var data = write(IO, CHOICE, new Order("a", "02"));
        final var edits = List.<Consumer<XSSFWorkbook>>of(
                b -> b.setSheetName(0, "其他"),
                b -> b.setSheetName(1, "伪造"),
                b -> b.setSheetHidden(1, false),
                b -> b.setSheetHidden(0, true),
                b -> b.setSheetOrder("_stronger_options", 0),
                b -> b.createSheet("附加"),
                b -> b.getCTWorkbook().getSheets().getSheetArray(1).setId("rId9999"),
                b -> b.getCTWorkbook().getSheets().getSheetArray(1)
                        .setId(b.getCTWorkbook().getSheets().getSheetArray(0).getId()));
        for (final var change : edits) {
            rejectFormat(edit(data, change), CHOICE);
        }
        rejectFormat(data, LABEL);
        rejectFormat(changeRelationship(data, "/worksheet\"", "/chartsheet\""), CHOICE);
        rejectFormat(changeRelationship(data, "Target=\"worksheets/sheet2.xml\"",
                "TargetMode=\"External\" Target=\"https://example.invalid/sheet2.xml\""), CHOICE);
        final var ordinary = ExcelSchema.bean("订单", Order::new)
                .text("单号", r -> r.id, (r, v) -> r.id = v)
                .text("渠道", r -> r.code, (r, v) -> r.code = v).build();
        final var failure = assertThrows(ExcelReadException.class, () -> ExcelIO.read(new ByteArrayInputStream(data),
                ordinary, new ReadOptions(1, 1, 1), (r, n) -> null, batch -> fail()));
        assertEquals(ExcelReadException.Stage.FORMAT, failure.stage());
        assertEquals(0, failure.report().checkedRows());
        assertEquals(1, read(IO, CHOICE, rows(cells("单号", "渠道"), cells("a", "门店 [02]")),
                new ArrayList<>()).acknowledgedRows());
    }

    private byte[] changeRelationship(final byte[] data, final String before, final String after) throws IOException {
        final var file = Files.write(directory.resolve("source.xlsx"), data);
        final var result = new ByteArrayOutputStream();
        try (final var zip = new ZipFile(file.toFile()); final var out = new ZipOutputStream(result)) {
            for (final var entry : zip.stream().toList()) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                try (final var input = zip.getInputStream(entry)) {
                    if ("xl/_rels/workbook.xml.rels".equals(entry.getName())) {
                        final String xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                        final String target = xml.contains(before) ? before : before.replace("Target=\"", "Target=\"/xl/");
                        final String modified = xml.replace(target, after);
                        assertNotEquals(xml, modified);
                        out.write(modified.getBytes(StandardCharsets.UTF_8));
                    } else {
                        input.transferTo(out);
                    }
                }
                out.closeEntry();
            }
        }
        return result.toByteArray();
    }

    private static void rejectFormat(final byte[] data, final ExcelDictSchema<Order> schema) {
        final var failure = assertThrows(ExcelReadException.class, () -> IO.read(new ByteArrayInputStream(data),
                schema, new ReadOptions(1, 1, 1), (r, n) -> fail(), batch -> fail()));
        assertEquals(ExcelReadException.Stage.FORMAT, failure.stage());
        assertEquals(0, failure.report().checkedRows());
    }

    @Test
    void authorizesFromCurrentOptionsEvenAfterTamperingOrRemovingValidation() throws IOException {
        final var template = write(IO, CHOICE);
        final var data = edit(template, b -> {
            final var sheet = b.getSheetAt(0);
            sheet.getCTWorksheet().unsetDataValidations();
            b.getSheetAt(1).createRow(7).createCell(0).setCellValue("越权 [99]");
            sheet.createRow(1).createCell(1).setCellValue("门店 [02]");
        });
        final var saved = new ArrayList<Order>();
        assertEquals(1, read(IO, CHOICE, data, saved).acknowledgedRows());
        assertEquals("02", saved.getFirst().code);
        final var denied = read(channels(List.of(CHANNELS.getFirst())), CHOICE, data, saved);
        assertEquals("DICT_CHOICE_INVALID", denied.errors().getFirst().error().code());
        final var pasted = edit(data, b -> b.getSheetAt(0).createRow(2).createCell(1).setCellValue("越权 [99]"));
        final var issue = read(IO, CHOICE, pasted, saved).errors().getFirst();
        assertEquals(3, issue.rowNumber());
        assertEquals(2, issue.columnNumber());
        assertEquals("DICT_CHOICE_INVALID", issue.error().code());
        final var formula = edit(data, b -> {
            final var cell = b.getSheetAt(0).createRow(2).createCell(1);
            cell.setCellFormula("1+1");
            cell.setCellValue("门店 [02]");
        });
        assertEquals("FORMULA", read(IO, CHOICE, formula, saved).errors().getFirst().error().code());
        assertEquals(1, saved.size());
    }
}
