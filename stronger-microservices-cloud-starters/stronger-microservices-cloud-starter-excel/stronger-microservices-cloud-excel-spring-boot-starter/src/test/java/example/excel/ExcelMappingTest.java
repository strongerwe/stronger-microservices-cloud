package example.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelDict;
import io.stronger.excel.spring.annotation.ExcelSheet;
import io.stronger.excel.spring.exception.ExcelMappingException;
import io.stronger.excel.spring.web.DefaultExcelDownloads;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import static example.excel.Samples.*;
import static io.stronger.excel.spring.annotation.ExcelDictMode.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证列布局、调用方资源归属和非法声明的失败时点
 *
 * <p>类型：class；源文件：ExcelMappingTest.java</p>
 * <p>创建时间：2026/12/31 22:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public class ExcelMappingTest {

    @Test
    void compactPhysicalColumnsAndSparseRows() throws IOException {
        final var excel = excel(OPTIONS);
        final var sparse = new Order();
        sparse.setId("01");
        final var data = write(excel, Order.class, List.of(order(0), new Order(), sparse));
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(data))) {
            final var header = book.getSheetAt(0).getRow(0);
            assertEquals(7, header.getLastCellNum());
            assertEquals(List.of("订单号", "渠道", "状态", "原渠道码", "原渠道名", "数量", "启用"),
                    IntStream.range(0, 7).mapToObj(i -> header.getCell(i).getStringCellValue()).toList());
            assertFalse(book.getSheetAt(0).getRow(1).toString().contains("secret"));
        }
        final var saved = new ArrayList<Order>();
        final var result = excel.read(new ByteArrayInputStream(data), Order.class, new ReadOptions(1, 3, 1),
                (v, n) -> null, batch -> saved.add(batch.rows().getFirst().value()));
        assertEquals(2, result.acknowledgedBatches());
        assertEquals(4, result.lastAcknowledgedRow());
        assertEquals("000", saved.getFirst().getId());
        assertNull(saved.getFirst().secret);
        assertEquals("01", saved.getFirst().getChannel());
        assertEquals("02", saved.getFirst().getOriginal());
        assertEquals(0, saved.getFirst().getQuantity());
        assertFalse(saved.getFirst().getActive());
        assertEquals("01", saved.getLast().getId());
        assertNull(saved.getLast().getChannel());
        assertNull(saved.getLast().getQuantity());
        assertNull(saved.getLast().getActive());
    }

    @Test
    void neverClosesCallerResources() {
        final var excel = excel(OPTIONS);
        for (final boolean broken : List.of(false, true)) {
            final var closed = new AtomicBoolean();
            final var out = new ByteArrayOutputStream() {
                @Override
                public void close() {
                    closed.set(true);
                }
            };
            try (final var source = List.of(order(1)).stream().onClose(() -> closed.set(true))) {
                if (broken) {
                    assertThrows(ExcelWriteException.class, () -> excel.write(out, Order.class,
                            source.peek(v -> { throw new IllegalStateException(); }).iterator()));
                } else {
                    excel.write(out, Order.class, source.iterator());
                }
                final var input = new ByteArrayInputStream(out.toByteArray()) {
                    @Override
                    public void close() {
                        closed.set(true);
                    }
                };
                if (broken) {
                    assertThrows(ExcelReadException.class, () -> excel.read(input, Order.class,
                            (v, n) -> null, batch -> fail()));
                } else {
                    assertEquals(1, excel.read(input, Order.class, (v, n) -> null, batch -> {}).acknowledgedRows());
                }
                assertFalse(closed.get());
            }
            assertTrue(closed.get());
        }
    }

    @Test
    void rejectsBeforeAnySideEffect() {
        final var excel = excel(types -> fail());
        final var downloads = new DefaultExcelDownloads(excel);
        final var input = new ByteArrayInputStream(new byte[20]);
        final var response = new MockHttpServletResponse();
        for (final var model : List.of(MissingSheet.class, NoRows.class, NoConstructor.class, Zero.class,
                Repeated.class, Collision.class, StaticColumn.class, ReadOnly.class, MissingSetter.class,
                Unsupported.class, Orphan.class, MissingEnum.class, WrongEnum.class, BadPair.class,
                BadLabel.class, NumberDict.class, BadSheet.class)) {
            final var failure = assertThrows(ExcelMappingException.class,
                    () -> excel.read(input, model, (v, n) -> fail(), batch -> fail()));
            assertTrue(failure.getMessage().contains(model.getName()));
            assertFalse(failure.getMessage().contains("secret"));
            if (model == MissingSetter.class) {
                assertTrue(failure.getMessage().contains(".code"));
            }
            assertThrows(ExcelMappingException.class, () -> downloads.template(response, "模板", model));
            assertThrows(ExcelMappingException.class, () -> downloads.export(response, "订单", model, () -> fail()));
        }
        assertEquals(20, input.available());
        assertTrue(response.getHeaderNames().isEmpty());
        assertEquals(0, response.getContentAsByteArray().length);
    }

    /**
     * 验证MissingSheet非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */

    public static class MissingSheet {
        @ExcelColumn(value = "原码", order = 1)
        String code;
    }

    /**
     * 验证NoRows非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class NoRows {
        String secret;
    }

    /**
     * 验证NoConstructor非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class NoConstructor {
        private NoConstructor() {}
    }

    /**
     * 验证Zero非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Zero {
        @ExcelColumn(value = "原码", order = 0)
        String code;
    }

    /**
     * 验证Repeated非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Repeated {
        @ExcelColumn(value = "原码", order = 1)
        String code;
        @ExcelColumn(value = "名称", order = 1)
        String name;
    }

    /**
     * 验证Collision非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Collision {
        @ExcelColumn(value = "原码", order = 1)
        @ExcelDict(type = "channel", mode = PAIR, labelHeader = "原码")
        String code;
    }

    /**
     * 验证StaticColumn非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class StaticColumn {
        @ExcelColumn(value = "原码", order = 1)
        static String code;
    }

    /**
     * 验证ReadOnly非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class ReadOnly {
        @ExcelColumn(value = "原码", order = 1)
        final String code = "secret";
    }

    /**
     * 验证MissingSetter非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class MissingSetter {
        @ExcelColumn(value = "原码", order = 1)
        String code;
        public String getCode() { return code; }
    }

    /**
     * 订单表的Unsupported列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Unsupported {
        @ExcelColumn(value = "原码", order = 1)
        private Long code;

        public Long getCode() {
            return code;
        }

        public void setCode(final Long code) {
            this.code = code;
        }
    }

    /**
     * 验证Orphan非法声明
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Orphan {
        @ExcelDict(type = "channel", mode = CHOICE)
        String code;
    }

    /**
     * 订单表的MissingEnum列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class MissingEnum {
        @ExcelColumn(value = "原码", order = 1)
        @ExcelDict(type = "sys.x", mode = CHOICE)
        private String code;

        public String getCode() {
            return code;
        }

        public void setCode(final String code) {
            this.code = code;
        }
    }

    /**
     * 订单表的WrongEnum列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class WrongEnum {
        @ExcelColumn(value = "原码", order = 1)
        @ExcelDict(type = "channel", mode = LABEL, enumClass = Status.class)
        private String code;

        public String getCode() {
            return code;
        }

        public void setCode(final String code) {
            this.code = code;
        }
    }

    /**
     * 订单表的BadPair列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class BadPair {
        @ExcelColumn(value = "原码", order = 1)
        @ExcelDict(type = "channel", mode = PAIR)
        private String code;

        public String getCode() {
            return code;
        }

        public void setCode(final String code) {
            this.code = code;
        }
    }

    /**
     * 订单表的BadLabel列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class BadLabel {
        @ExcelColumn(value = "原码", order = 1)
        @ExcelDict(type = "channel", mode = LABEL, labelHeader = "错误")
        private String code;

        public String getCode() {
            return code;
        }

        public void setCode(final String code) {
            this.code = code;
        }
    }

    /**
     * 订单表的NumberDict列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class NumberDict {
        @ExcelColumn(value = "原码", order = 1)
        @ExcelDict(type = "channel", mode = CHOICE)
        private Integer code;

        public Integer getCode() {
            return code;
        }

        public void setCode(final Integer code) {
            this.code = code;
        }
    }

    /**
     * 错误/表名表的BadSheet列映射
     *
     * <p>类型：class；源文件：ExcelMappingTest.java</p>
     * <p>创建时间：2026/12/31 22:21</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("错误/表名")
    public static class BadSheet {
        @ExcelColumn(value = "编码", order = 1)
        private String code;

        public String getCode() {
            return code;
        }

        public void setCode(final String code) {
            this.code = code;
        }
    }
}
