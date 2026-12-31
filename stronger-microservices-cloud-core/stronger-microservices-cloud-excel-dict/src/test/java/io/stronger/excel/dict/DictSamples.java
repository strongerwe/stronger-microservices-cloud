package io.stronger.excel.dict;

import io.stronger.dict.DictEnum;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static io.stronger.excel.dict.DictSource.business;
import static io.stronger.excel.dict.DictSource.system;

/**
 * 构造字典读写样本并用独立工作簿模型模拟用户填表
 *
 * <p>类型：class；源文件：DictSamples.java</p>
 * <p>创建时间：2026/12/31 17:47</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class DictSamples {

    /**
     * 验证保持声明顺序和前导零的本地状态
     *
     * <p>类型：enum；源文件：DictSamples.java</p>
     * <p>创建时间：2026/12/31 17:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    enum Status implements DictEnum {
        FIRST, SECOND;

        public String getCode() {
            return this == FIRST ? "01" : "1";
        }

        public String getLabel() {
            return name();
        }
    }

    /**
     * 同时携带普通属性和原码属性的订单
     *
     * <p>类型：class；源文件：DictSamples.java</p>
     * <p>创建时间：2026/12/31 17:47</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    static final class Order {
        String id;
        String code;
        String state;
        String other;
        Integer count;
        Boolean active;

        Order() {
        }

        Order(final String id, final String code) {
            this.id = id;
            this.code = code;
        }
    }

    static final List<DictOption> CHANNELS = List.of(new DictOption("01", "门店"), new DictOption("02", "门店"),
            new DictOption("03", "线上"), new DictOption("A] [B", "=直销, [甲]"));
    static final DictSource CHANNEL = business("channel");
    static final DictSource STATUS = system("sys.order_status", Status.class);
    static final ExcelDictIO IO = channels(CHANNELS);
    static final ExcelDictSchema<Order> CHOICE = base()
            .choice("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v).build();
    static final ExcelDictSchema<Order> LABEL = base()
            .label("渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v).build();
    static final ExcelDictSchema<Order> PAIR = base()
            .pair("渠道码", "渠道", CHANNEL, r -> r.code, (r, v) -> r.code = v).build();

    private DictSamples() {
    }

    static ExcelDictSchema.Builder<Order> base() {
        return ExcelDictSchema.bean("订单", Order::new).text("单号", r -> r.id, (r, v) -> r.id = v);
    }

    static ExcelDictIO channels(final List<DictOption> options) {
        return ExcelDictIO.using(types -> Map.of("channel", options));
    }

    static byte[] write(final ExcelDictIO io, final ExcelDictSchema<Order> schema, final Order... orders) {
        final var out = new ByteArrayOutputStream();
        io.write(out, schema, List.of(orders).iterator());
        return out.toByteArray();
    }

    static byte[] edit(final byte[] data, final Consumer<XSSFWorkbook> change) throws IOException {
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(data))) {
            change.accept(book);
            final var out = new ByteArrayOutputStream();
            book.write(out);
            return out.toByteArray();
        }
    }

    static byte[] rows(final String[] headers, final String[]... values) throws IOException {
        try (final var book = new XSSFWorkbook()) {
            final var sheet = book.createSheet("订单");
            for (int i = 0; i <= values.length; i++) {
                final var row = sheet.createRow(i);
                final var cells = i == 0 ? headers : values[i - 1];
                for (int col = 0; col < cells.length; col++) {
                    if (cells[col] != null) {
                        row.createCell(col).setCellValue(cells[col]);
                    }
                }
            }
            final var out = new ByteArrayOutputStream();
            book.write(out);
            return out.toByteArray();
        }
    }

    static String[] cells(final String... values) {
        return values;
    }

    static ReadReport read(final ExcelDictIO io, final ExcelDictSchema<Order> schema, final byte[] data,
                           final List<Order> saved) {
        return io.read(new ByteArrayInputStream(data), schema, ReadOptions.defaults(), (r, n) -> null,
                batch -> batch.rows().forEach(row -> saved.add(row.value())));
    }
}
