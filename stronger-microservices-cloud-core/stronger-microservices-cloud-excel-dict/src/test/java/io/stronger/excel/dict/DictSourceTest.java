package io.stronger.excel.dict;

import io.stronger.dict.DictEnum;
import io.stronger.excel.exception.ExcelWriteException;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static io.stronger.excel.dict.DictSamples.*;
import static io.stronger.excel.dict.DictSource.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 检查本地枚举来源和编译后的物理列约束
 *
 * <p>类型：class；源文件：DictSourceTest.java</p>
 * <p>创建时间：2026/12/31 17:47</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class DictSourceTest {

    /**
     * 用于模拟无候选的系统类型
     *
     * <p>类型：enum；源文件：DictSourceTest.java</p>
     * <p>创建时间：2026/12/31 17:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    enum Empty implements DictEnum {
        ;
        public String getCode() { return ""; }
        public String getLabel() { return ""; }
    }

    /**
     * 用于模拟无效的候选文本
     *
     * <p>类型：enum；源文件：DictSourceTest.java</p>
     * <p>创建时间：2026/12/31 17:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    enum Blank implements DictEnum {
        ONE;
        public String getCode() { return "A"; }
        public String getLabel() { return " "; }
    }

    /**
     * 用于模拟同类型多次声明同一编码
     *
     * <p>类型：enum；源文件：DictSourceTest.java</p>
     * <p>创建时间：2026/12/31 17:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    enum Duplicate implements DictEnum {
        ONE, TWO;
        public String getCode() { return "A"; }
        public String getLabel() { return name(); }
    }

    /**
     * 用于验证同类型冲突绑定
     *
     * <p>类型：enum；源文件：DictSourceTest.java</p>
     * <p>创建时间：2026/12/31 17:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    enum Other implements DictEnum {
        ONE;
        public String getCode() { return "A"; }
        public String getLabel() { return name(); }
    }

    @Test
    void rejectsInvalidSourcesAndPhysicalColumns() {
        assertThrows(IllegalArgumentException.class, () -> business("sys.status"));
        assertThrows(IllegalArgumentException.class, () -> business(" "));
        assertThrows(IllegalArgumentException.class, () -> system("sys.", Status.class));
        assertThrows(IllegalArgumentException.class, () -> system("status", Status.class));
        assertThrows(IllegalArgumentException.class, () -> system("sys.a", Empty.class));
        assertThrows(IllegalArgumentException.class, () -> system("sys.a", Blank.class));
        assertThrows(IllegalArgumentException.class, () -> system("sys.a", Duplicate.class));
        assertThrows(IllegalArgumentException.class, () -> base()
                .choice(null, CHANNEL, r -> r.code, (r, v) -> r.code = v).build());
        assertThrows(IllegalArgumentException.class, () -> base()
                .choice("状态", STATUS, r -> r.state, (r, v) -> r.state = v)
                .label("原状态", system("sys.order_status", Other.class), r -> r.other, (r, v) -> r.other = v));
        for (final var name : List.of(" ", "名称/", "_STRONGER_OPTIONS")) {
            assertThrows(IllegalArgumentException.class, () -> ExcelDictSchema.bean(name, Order::new)
                    .choice("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v).build());
        }
        for (final var header : List.of("单号", "渠道码", " ")) {
            assertThrows(IllegalArgumentException.class, () -> base()
                    .pair("渠道码", header, CHANNEL, r -> r.code, (r, v) -> r.code = v).build());
        }
    }

    @Test
    void preservesOriginalCodesAndOrderWithoutExternalLookup() throws IOException {
        final var schema = base().choice("状态", STATUS, r -> r.code, (r, v) -> r.code = v)
                .pair("状态码", "状态名", system("sys.order_status", Status.class),
                        r -> r.code, (r, v) -> r.other = v)
                .integer("数量", r -> r.count, (r, v) -> r.count = v)
                .bool("可用", r -> r.active, (r, v) -> r.active = v).build();
        final var io = ExcelDictIO.using(types -> fail("不允许回源"));
        final var first = new Order("a", "01");
        first.active = true;
        final var data = write(io, schema, first, new Order("b", "1"));
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(data))) {
            final var header = book.getSheetAt(0).getRow(0);
            assertEquals(List.of("单号", "状态", "状态码", "状态名", "数量", "可用"),
                    java.util.stream.IntStream.range(0, 6).mapToObj(i -> header.getCell(i).getStringCellValue()).toList());
            assertEquals("FIRST [01]", book.getSheetAt(1).getRow(0).getCell(0).getStringCellValue());
            assertEquals("SECOND [1]", book.getSheetAt(1).getRow(1).getCell(0).getStringCellValue());
        }
        final var saved = new ArrayList<Order>();
        assertEquals(2, read(ExcelDictIO.local(), schema, data, saved).acknowledgedRows());
        assertEquals(List.of("01", "1"), saved.stream().map(r -> r.code).toList());
        assertEquals("01", saved.getFirst().other);
        assertTrue(saved.getFirst().active);
        assertEquals(ExcelWriteException.Stage.CONVERT, assertThrows(ExcelWriteException.class,
                () -> write(io, schema, new Order("c", "99"))).stage());
    }
}
