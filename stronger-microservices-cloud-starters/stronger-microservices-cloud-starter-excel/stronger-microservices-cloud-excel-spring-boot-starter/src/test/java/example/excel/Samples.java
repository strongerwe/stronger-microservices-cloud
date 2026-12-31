package example.excel;

import io.stronger.dict.DictEnum;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.spring.StrongerExcel;
import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelDict;
import io.stronger.excel.spring.annotation.ExcelSheet;
import io.stronger.excel.spring.mapping.DefaultStrongerExcel;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static io.stronger.excel.spring.annotation.ExcelDictMode.*;

/**
 * 提供独立业务包中的模型、候选与文件样本
 *
 * <p>类型：class；源文件：Samples.java</p>
 * <p>创建时间：2026/12/31 22:19</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class Samples {

    static final List<DictOption> CHANNELS = List.of(new DictOption("01", "门店"),
            new DictOption("02", "门店"), new DictOption("03", "=直销, [华东]"));
    static final ExcelDictOptionsProvider OPTIONS = types -> Map.of("channel", CHANNELS);

    private Samples() {
    }

    /**
     * 统计本地枚举初始化次数
     *
     * <p>类型：enum；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Status implements DictEnum {
        PAID;

        static final AtomicInteger READS = new AtomicInteger();

        public String getCode() {
            READS.incrementAndGet();
            return "01";
        }

        public String getLabel() {
            return "已付";
        }
    }

    /**
     * 订单表的Order列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Order {
        @ExcelColumn(value = "启用", order = 60)
        private Boolean active;

        @ExcelColumn(value = "订单号", order = 1)
        private String id;

        @ExcelColumn(value = "渠道", order = 3)
        @ExcelDict(type = "channel", mode = CHOICE)
        private String channel;

        @ExcelColumn(value = "原渠道码", order = 9)
        @ExcelDict(type = "channel", mode = PAIR, labelHeader = "原渠道名")
        private String original;

        @ExcelColumn(value = "数量", order = 15)
        private Integer quantity;

        @ExcelColumn(value = "状态", order = 8)
        @ExcelDict(type = "sys.order_status", mode = LABEL, enumClass = Status.class)
        private String status;

        String secret;
        public Boolean getActive() {
            return active;
        }

        public void setActive(final Boolean active) {
            this.active = active;
        }

        public String getId() {
            return id;
        }

        public void setId(final String id) {
            this.id = id;
        }

        public String getChannel() {
            return channel;
        }

        public void setChannel(final String channel) {
            this.channel = channel;
        }

        public String getOriginal() {
            return original;
        }

        public void setOriginal(final String original) {
            this.original = original;
        }

        public Integer getQuantity() {
            return quantity;
        }

        public void setQuantity(final Integer quantity) {
            this.quantity = quantity;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(final String status) {
            this.status = status;
        }
    }

    /**
     * 订单表的Plain列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Plain {
        @ExcelColumn(value = "订单号", order = 1)
        private String id;

        public String getId() {
            return id;
        }

        public void setId(final String id) {
            this.id = id;
        }
    }

    /**
     * 订单表的Local列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Local {
        @ExcelColumn(value = "状态", order = 1)
        @ExcelDict(type = "sys.order_status", mode = LABEL, enumClass = Status.class)
        private String status;

        public String getStatus() {
            return status;
        }

        public void setStatus(final String status) {
            this.status = status;
        }
    }

    /**
     * 订单表的Label列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Label {
        @ExcelColumn(value = "渠道", order = 1)
        @ExcelDict(type = "channel", mode = LABEL)
        private String channel;

        public String getChannel() {
            return channel;
        }

        public void setChannel(final String channel) {
            this.channel = channel;
        }
    }

    /**
     * 订单表的Pair列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Pair {
        @ExcelColumn(value = "编码", order = 1)
        @ExcelDict(type = "channel", mode = PAIR, labelHeader = "原渠道名")
        private String channel;

        public String getChannel() {
            return channel;
        }

        public void setChannel(final String channel) {
            this.channel = channel;
        }
    }

    /**
     * 订单表的Choices列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Choices {
        @ExcelColumn(value = "渠道", order = 1)
        @ExcelDict(type = "channel", mode = CHOICE)
        private String channel;

        @ExcelColumn(value = "原渠道", order = 2)
        @ExcelDict(type = "channel", mode = CHOICE)
        private String other;

        public String getChannel() {
            return channel;
        }

        public void setChannel(final String channel) {
            this.channel = channel;
        }

        public String getOther() {
            return other;
        }

        public void setOther(final String other) {
            this.other = other;
        }
    }

    /**
     * 订单表的Mixed列映射
     *
     * <p>类型：class；源文件：Samples.java</p>
     * <p>创建时间：2026/12/31 22:19</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    @ExcelSheet("订单")
    public static class Mixed {
        @ExcelColumn(value = "渠道", order = 1)
        @ExcelDict(type = "channel", mode = CHOICE)
        private String channel;

        @ExcelColumn(value = "原渠道", order = 2)
        @ExcelDict(type = "channel", mode = PAIR, labelHeader = "原渠道名")
        private String other;

        @ExcelColumn(value = "状态", order = 3)
        @ExcelDict(type = "sys.order_status", mode = LABEL, enumClass = Status.class)
        private String status;

        @ExcelColumn(value = "地区", order = 4)
        @ExcelDict(type = "area", mode = LABEL)
        private String area;

        public String getChannel() {
            return channel;
        }

        public void setChannel(final String channel) {
            this.channel = channel;
        }

        public String getOther() {
            return other;
        }

        public void setOther(final String other) {
            this.other = other;
        }

        public String getStatus() {
            return status;
        }

        public void setStatus(final String status) {
            this.status = status;
        }

        public String getArea() {
            return area;
        }

        public void setArea(final String area) {
            this.area = area;
        }
    }

    static Order order(final int index) {
        final var value = new Order();
        value.setId("00" + index);
        value.setChannel(CHANNELS.get(index % CHANNELS.size()).code());
        value.setOriginal("02");
        value.setQuantity(index);
        value.setActive(false);
        value.setStatus("01");
        value.secret = "secret";
        return value;
    }

    static StrongerExcel excel(final ExcelDictOptionsProvider provider) {
        final var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("options", provider);
        return new DefaultStrongerExcel(beans.getBeanProvider(ExcelDictOptionsProvider.class));
    }

    static <T> byte[] write(final StrongerExcel excel, final Class<T> type, final List<T> rows) {
        final var output = new ByteArrayOutputStream();
        excel.write(output, type, rows.iterator());
        return output.toByteArray();
    }

    static byte[] edit(final byte[] data, final Consumer<XSSFWorkbook> action) throws IOException {
        try (final var book = new XSSFWorkbook(new ByteArrayInputStream(data))) {
            action.accept(book);
            final var output = new ByteArrayOutputStream();
            book.write(output);
            return output.toByteArray();
        }
    }
}
