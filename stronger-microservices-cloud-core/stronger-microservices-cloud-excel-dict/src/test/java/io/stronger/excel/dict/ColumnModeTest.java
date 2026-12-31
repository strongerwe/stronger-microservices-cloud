package io.stronger.excel.dict;

import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static io.stronger.excel.dict.DictSamples.*;
import static io.stronger.excel.dict.exception.ExcelDictException.Reason.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 对照完整下拉文本、唯一标签和对账双列的读写规则
 *
 * <p>类型：class；源文件：ColumnModeTest.java</p>
 * <p>创建时间：2026/12/31 17:49</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class ColumnModeTest {

    @Test
    void matchesTheWholeChoiceIncludingDelimitersAndRejectsCollisions() throws IOException {
        final var saved = new ArrayList<Order>();
        final var data = rows(cells("单号", "渠道"), cells("1", "门店 [02]"), cells("2", "=直销, [甲] [A] [B]"));
        assertEquals(2, read(IO, CHOICE, data, saved).acknowledgedRows());
        assertEquals(List.of("02", "A] [B"), saved.stream().map(r -> r.code).toList());
        for (final var invalid : List.of("门店", "门店 [02] ", "旧名 [02]", "门店 [2]", "=直销, [甲] [a] [B]")) {
            reject(IO, CHOICE, rows(cells("单号", "渠道"), cells("a", invalid)), "DICT_CHOICE_INVALID");
        }
        // 两项逐字展开后都是 A [B] [C]。
        final var collision = channels(List.of(new DictOption("B] [C", "A"), new DictOption("C", "A [B]")));
        assertEquals(CHOICE_COLLISION, assertThrows(ExcelDictException.class, () -> write(collision, CHOICE)).reason());
        assertEquals(CHOICE_COLLISION, assertThrows(ExcelDictException.class,
                () -> read(collision, CHOICE, data, saved)).reason());
        assertDoesNotThrow(() -> write(collision, LABEL));
    }

    @Test
    void requiresUniqueLabelsOnlyForTheLabelMode() throws IOException {
        final var saved = new ArrayList<Order>();
        final var headers = cells("单号", "渠道");
        assertEquals(1, read(IO, LABEL, rows(headers, cells("a", "线上")), saved).validRows());
        assertEquals("03", saved.getFirst().code);
        reject(IO, LABEL, rows(headers, cells("a", "门店")), "DICT_LABEL_AMBIGUOUS");
        reject(IO, LABEL, rows(headers, cells("a", "线上 ")), "DICT_LABEL_UNKNOWN");
        assertEquals(AMBIGUOUS_LABEL, assertThrows(ExcelDictException.class, () -> write(IO, LABEL)).reason());
        assertDoesNotThrow(() -> write(IO, CHOICE));
    }

    @Test
    void treatsTheCodeAsAuthoritativeAndKeepsBothEmptyCellsNullable() throws IOException {
        final var exported = write(IO, PAIR, new Order("a", "99"));
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(exported))) {
            final var row = book.getSheetAt(0).getRow(1);
            assertEquals("99", row.getCell(1).getStringCellValue());
            assertNull(row.getCell(2));
        }
        reject(IO, PAIR, exported, "DICT_CODE_UNKNOWN");
        final var headers = cells("单号", "渠道码", "渠道");
        reject(IO, PAIR, rows(headers, cells("a", null, "门店")), "DICT_CODE_MISSING");
        final var data = rows(headers, cells("a", "02", "任意名称"), cells(), cells("b"), cells("c", "03"));
        final var saved = new ArrayList<Order>();
        assertEquals(3, read(IO, PAIR, data, saved).checkedRows());
        assertEquals("02", saved.getFirst().code);
        assertNull(saved.get(1).code);
        assertEquals("03", saved.getLast().code);
        for (final var schema : List.of(CHOICE, LABEL)) {
            final var error = assertThrows(ExcelWriteException.class, () -> write(channels(List.of(CHANNELS.getFirst())),
                    schema, new Order("a", "01"), new Order("b", "99")));
            assertEquals(ExcelWriteException.Stage.CONVERT, error.stage());
            assertEquals(1, error.processedRows());
        }
    }

    @Test
    void handlesExplicitEmptyGroupsWithoutTreatingThemAsMissing() throws IOException {
        final var empty = channels(List.of());
        final var output = new ByteArrayOutputStream();
        assertEquals(EMPTY_CHOICE, assertThrows(ExcelDictException.class,
                () -> empty.write(output, CHOICE, Collections.emptyIterator())).reason());
        assertEquals(EMPTY_CHOICE, assertThrows(ExcelDictException.class, () -> empty.write(output, CHOICE,
                Stream.<Order>generate(() -> fail("不应取数")).iterator())).reason());
        assertEquals(0, output.size());
        reject(empty, CHOICE, write(IO, CHOICE, new Order("1", "02")), "DICT_CHOICE_INVALID");
        reject(empty, LABEL, rows(cells("单号", "渠道"), cells("1", "线上")), "DICT_LABEL_UNKNOWN");
        reject(empty, PAIR, write(IO, PAIR, new Order("1", "02")), "DICT_CODE_UNKNOWN");
        for (final var schema : List.of(CHOICE, LABEL, PAIR)) {
            final var data = write(channels(List.of(CHANNELS.getFirst())), schema, new Order("1", null));
            final var report = empty.read(new ByteArrayInputStream(data), schema, ReadOptions.defaults(), (r, n) -> {
                assertNull(r.code);
                return null;
            }, batch -> assertEquals(1, batch.rows().size()));
            assertEquals(1, report.acknowledgedRows());
        }
    }

    private static void reject(final ExcelDictIO io, final ExcelDictSchema<Order> schema, final byte[] data,
                               final String expected) {
        final var report = io.read(new ByteArrayInputStream(data), schema, ReadOptions.defaults(),
                (r, n) -> fail("不应执行业务校验"), batch -> fail("不应交付"));
        assertEquals(1, report.invalidRows());
        final var error = report.errors().getFirst();
        assertEquals(2, error.rowNumber());
        assertEquals(2, error.columnNumber());
        assertEquals(expected, error.error().code());
    }
}
