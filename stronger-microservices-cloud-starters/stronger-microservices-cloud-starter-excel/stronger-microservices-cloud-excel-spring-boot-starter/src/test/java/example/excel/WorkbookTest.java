package example.excel;

import io.stronger.excel.dict.DictSource;
import io.stronger.excel.dict.ExcelDictIO;
import io.stronger.excel.dict.ExcelDictSchema;
import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ValidationError;
import io.stronger.excel.spring.StrongerExcel;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static example.excel.Samples.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 交叉验证手工与注解映射的文件布局、权限和错误顺序
 *
 * <p>类型：class；源文件：WorkbookTest.java</p>
 * <p>创建时间：2026/12/31 22:24</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class WorkbookTest {

    @TempDir
    Path directory;

    private final StrongerExcel excel = excel(OPTIONS);

    @Test
    void crossReadsTemplatesAndData() throws IOException {
        final var source = DictSource.business("channel");
        final var schema = ExcelDictSchema.bean("订单", Choices::new)
                .choice("渠道", source, Choices::getChannel, Choices::setChannel)
                .choice("原渠道", source, Choices::getOther, Choices::setOther).build();
        final var v2 = ExcelDictIO.using(OPTIONS);
        final var item = new Choices();
        item.setChannel("02");
        item.setOther("03");
        for (final var rows : List.of(List.<Choices>of(), List.of(item))) {
            final var manual = new ByteArrayOutputStream();
            final var annotated = new ByteArrayOutputStream();
            v2.write(manual, schema, rows.iterator());
            if (rows.isEmpty()) {
                excel.writeTemplate(annotated, Choices.class);
            } else {
                excel.write(annotated, Choices.class, rows.iterator());
            }
            final var saved = new ArrayList<Choices>();
            final var one = v2.read(new ByteArrayInputStream(annotated.toByteArray()), schema,
                    ReadOptions.defaults(), (v, n) -> null, b -> saved.add(b.rows().getFirst().value()));
            final var two = excel.read(new ByteArrayInputStream(manual.toByteArray()), Choices.class,
                    (v, n) -> null, b -> saved.add(b.rows().getFirst().value()));
            assertEquals(one, two);
            assertEquals(rows.size(), one.acknowledgedRows());
            for (final var value : saved) {
                assertEquals("02", value.getChannel());
                assertEquals("03", value.getOther());
            }
            for (final var bytes : List.of(manual, annotated)) {
                final var file = Files.write(directory.resolve("book.xlsx"), bytes.toByteArray());
                try (final var zip = new ZipFile(file.toFile())) {
                    final var book = xml(zip, "workbook");
                    final var data = xml(zip, "worksheets/sheet1");
                    final var options = xml(zip, "worksheets/sheet2");
                    assertThat(book).contains("name=\"_stronger_options\"", "state=\"hidden\"")
                            .containsOnlyOnce("<definedName ").contains("$A$1:$A$3");
                    assertThat(data).contains("A2:A100001", "B2:B100001");
                    assertEquals(rows.size() + 1, data.split("<row ").length - 1);
                    assertThat(options).contains("门店 [02]", "=直销, [华东] [03]", "inlineStr").doesNotContain("<f>");
                }
            }
        }
        for (final var type : List.of(Plain.class, Pair.class, Local.class)) {
            final var out = new ByteArrayOutputStream();
            excel.writeTemplate(out, type);
            try (final var book = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
                assertEquals(1, book.getNumberOfSheets());
            }
        }
    }

    private static String xml(final ZipFile zip, final String name) throws IOException {
        try (final var stream = zip.getInputStream(zip.getEntry("xl/" + name + ".xml"))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void rejectsUnexpectedLayoutAndIgnoresWorkbookAuthority() throws IOException {
        final var data = write(excel, Order.class, List.of(order(1), order(2)));
        for (final var change : List.<Consumer<XSSFWorkbook>>of(
                b -> b.setSheetName(0, "其他"), b -> b.setSheetName(1, "其他"),
                b -> b.setSheetHidden(1, false), b -> b.setSheetHidden(0, true),
                b -> b.setSheetOrder("_stronger_options", 0), b -> b.createSheet("附加"),
                b -> b.getCTWorkbook().getSheets().getSheetArray(1).setId("rId999"))) {
            reject(edit(data, change));
        }
        reject(changeRelationship(data, "/worksheet\"", "/chartsheet\""));
        final var altered = edit(data, b -> {
            b.getSheetAt(0).getCTWorksheet().unsetDataValidations();
            b.getSheetAt(1).getRow(1).getCell(0).setCellValue("伪造 [02]");
            b.getSheetAt(0).getRow(1).getCell(4).setCellValue("忽略展示列");
        });
        final var saved = new ArrayList<String>();
        excel.read(new ByteArrayInputStream(altered), Order.class, (v, n) -> null, batch ->
                batch.rows().forEach(row -> {
                    assertEquals("02", row.value().getOriginal());
                    saved.add(row.value().getChannel());
                }));
        assertEquals(List.of("02", "03"), saved);
        final var restricted = excel(types -> Map.of("channel", CHANNELS.subList(0, 1)));
        final var report = restricted.read(new ByteArrayInputStream(altered), Order.class,
                (v, n) -> fail(), batch -> fail());
        assertEquals(2, report.invalidRows());
        assertEquals("DICT_CHOICE_INVALID", report.errors().getFirst().error().code());
    }

    private void reject(final byte[] bytes) {
        final var error = assertThrows(ExcelReadException.class, () -> excel.read(
                new ByteArrayInputStream(bytes), Order.class, (v, n) -> fail(), batch -> fail()));
        assertEquals(ExcelReadException.Stage.FORMAT, error.stage());
        assertEquals(0, error.report().checkedRows());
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

    @Test
    void prioritizesPhysicalThenDictionaryThenBusinessErrors() throws IOException {
        final var data = write(excel, Order.class, List.of(order(1)));
        for (final String code : List.of("FORMULA", "DICT_CHOICE_INVALID", "DICT_CODE_MISSING",
                "DICT_CODE_UNKNOWN", "BUSINESS")) {
            final var changed = edit(data, b -> {
                final var row = b.getSheetAt(0).getRow(1);
                if (code.equals("BUSINESS")) {
                    return;
                }
                row.getCell(3).setCellValue(code.equals("DICT_CODE_MISSING") ? "" : "secret");
                if (code.equals("FORMULA") || code.equals("DICT_CHOICE_INVALID")) {
                    row.getCell(1).setCellValue("secret");
                    if (code.equals("FORMULA")) {
                        row.getCell(5).setCellFormula("1+1");
                        row.getCell(5).setCellValue(2.0);
                    }
                }
            });
            final var report = excel.read(new ByteArrayInputStream(changed), Order.class, (v, n) -> {
                assertEquals("BUSINESS", code);
                return new ValidationError("订单号", "BUSINESS", "业务".repeat(200));
            }, batch -> fail());
            assertEquals(1, report.invalidRows());
            final var error = report.errors().getFirst();
            assertEquals(code, error.error().code());
            assertEquals(2, error.rowNumber());
            assertEquals(switch (code) {
                case "FORMULA" -> 6;
                case "DICT_CHOICE_INVALID" -> 2;
                case "BUSINESS" -> 1;
                default -> 4;
            }, error.columnNumber());
            assertThat(error.error().message()).doesNotContain("secret").hasSizeLessThanOrEqualTo(256);
        }
    }

    @Test
    void labelAndUnknownCodes() throws IOException {
        final var unique = excel(types -> Map.of("channel", CHANNELS.subList(1, 3)));
        final var label = new Label();
        label.setChannel("02");
        final var good = write(unique, Label.class, List.of(label));
        assertEquals(1, unique.read(new ByteArrayInputStream(good), Label.class, (v, n) -> null,
                batch -> assertEquals("02", batch.rows().getFirst().value().getChannel())).acknowledgedRows());
        final var invalid = edit(good, b -> b.getSheetAt(0).getRow(1).getCell(0).setCellValue("失效"));
        for (final var data : List.of(good, invalid)) {
            final var report = excel.read(new ByteArrayInputStream(data), Label.class,
                    (v, n) -> fail(), batch -> fail());
            assertEquals(data == good ? "DICT_LABEL_AMBIGUOUS" : "DICT_LABEL_UNKNOWN",
                    report.errors().getFirst().error().code());
        }
        assertEquals(ExcelDictException.Reason.AMBIGUOUS_LABEL, assertThrows(ExcelDictException.class,
                () -> excel.writeTemplate(OutputStream.nullOutputStream(), Label.class)).reason());
        label.setChannel("99");
        final var order = order(1);
        order.setChannel("99");
        assertEquals(ExcelWriteException.Stage.CONVERT, assertThrows(ExcelWriteException.class,
                () -> write(unique, Label.class, List.of(label))).stage());
        assertEquals(ExcelWriteException.Stage.CONVERT, assertThrows(ExcelWriteException.class,
                () -> write(excel, Order.class, List.of(order))).stage());
        final var pair = new Pair();
        pair.setChannel("99");
        final var data = write(excel, Pair.class, List.of(pair));
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(data))) {
            final var row = book.getSheetAt(0).getRow(1);
            assertEquals("99", row.getCell(0).getStringCellValue());
            assertNull(row.getCell(1));
        }
    }
}
