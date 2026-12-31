package example.exceldict;

import io.stronger.excel.dict.ExcelDictIO;
import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static example.exceldict.OrderRow.SCHEMA;

/**
 * 演示模板发布、当前授权反查、坏批拒绝和保存结果未知时的处理
 *
 * <p>类型：class；源文件：ExcelDictExample.java</p>
 * <p>创建时间：2026/12/31 17:54</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelDictExample {

    private static final List<DictOption> CHANNELS = List.of(
            new DictOption("01", "门店"), new DictOption("02", "门店"), new DictOption("03", "=直销, [华东]"));
    private static final ExcelDictIO EXCEL = ExcelDictIO.using(ExcelDictExample::loadOptions);
    private static final ReadOptions OPTIONS = new ReadOptions(2, 100_000, 100);

    private ExcelDictExample() {
    }

    // 实际应用按当前租户、语言和收件人权限查询，只有允许披露全集时才使用下拉。
    private static Map<String, List<DictOption>> loadOptions(final Set<String> types) {
        if (!types.equals(Set.of("channel"))) {
            throw new IllegalArgumentException("未定义的业务类型");
        }
        return Map.of("channel", CHANNELS);
    }

    public static void main(final String[] args) throws IOException {
        if (args.length == 0) {
            demonstrate();
        } else if (args.length == 2 && "template".equals(args[0])) {
            template(Path.of(args[1]).toAbsolutePath());
        } else if (args.length == 2 && "check".equals(args[0])) {
            check(Path.of(args[1]));
        } else {
            throw new IllegalArgumentException("可选参数为 template 或 check 加 XLSX 路径");
        }
    }

    private static void demonstrate() {
        final var orders = List.of(new OrderRow("A", "02"), new OrderRow("B", "01"), new OrderRow("C", "03"));
        final var out = new ByteArrayOutputStream();
        EXCEL.write(out, SCHEMA, orders.iterator());
        final var data = out.toByteArray();
        final var saved = new ArrayList<OrderRow>();
        final var result = EXCEL.read(new ByteArrayInputStream(data), SCHEMA, OPTIONS, ExcelDictExample::validate,
                batch -> batch.rows().forEach(row -> saved.add(row.value())));
        final var first = saved.getFirst();
        System.out.printf("确认=%d 首单渠道=%s 状态=%s 原渠道=%s%n",
                result.acknowledgedRows(), first.channel, first.status, first.original);

        // 模板发出后当前权限发生变化，第三行数据已不允许导入。
        final var restricted = ExcelDictIO.using(types -> Map.of("channel", CHANNELS.subList(0, 2)));
        final var rejected = restricted.read(new ByteArrayInputStream(data), SCHEMA, OPTIONS,
                ExcelDictExample::validate, batch -> save(batch.number(), false));
        final var issue = rejected.errors().getFirst();
        System.out.printf("第%d行第%d列 %s 已确认=%d%n", issue.rowNumber(), issue.columnNumber(),
                issue.error().code(), rejected.acknowledgedRows());

        try {
            EXCEL.read(new ByteArrayInputStream(data), SCHEMA, OPTIONS, ExcelDictExample::validate,
                    batch -> save(batch.number(), true));
        } catch (final ExcelReadException failure) {
            if (failure.stage() != ExcelReadException.Stage.CONSUME) {
                throw failure;
            }
            System.out.printf("保存异常 第%d批=%s 已确认=%d 先对账%n", failure.batch().number(),
                    failure.batch().delivery(), failure.report().acknowledgedRows());
        }
        try {
            ExcelDictIO.local().write(new ByteArrayOutputStream(), SCHEMA, orders.iterator());
        } catch (final ExcelDictException failure) {
            System.out.println("准备失败 " + failure.reason() + " 未发布文件");
        }
    }

    private static ValidationError validate(final OrderRow row, final Integer number) {
        return row.id == null || row.id.isBlank() ? new ValidationError("订单号", "REQUIRED", "请填写订单号") : null;
    }

    private static void save(final int batch, final boolean interrupt) {
        if (interrupt && batch == 2) {
            throw new IllegalStateException("模拟保存超时");
        }
    }

    private static void template(final Path target) throws IOException {
        final var temp = Files.createTempFile(target.getParent(), "orders-", ".part");
        try {
            try (final var out = Files.newOutputStream(temp)) {
                EXCEL.write(out, SCHEMA, Collections.emptyIterator());
            }
            Files.move(temp, target);
            System.out.println("已生成模板 " + target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void check(final Path saved) throws IOException {
        final var codes = new ArrayList<String>();
        try (final var input = Files.newInputStream(saved)) {
            final var result = EXCEL.read(input, SCHEMA, ReadOptions.defaults(), (row, n) -> null,
                    batch -> batch.rows().forEach(row -> codes.add("B" + row.rowNumber() + "=" + row.value().channel)));
            if (result.status() != ReadReport.Status.COMPLETED || !codes.equals(List.of("B2=02", "B3=03"))) {
                throw new IllegalStateException("请检查 B2 和 B3 的选择，停止原因 " + result.reason());
            }
        }
        System.out.println("回读原码 " + codes);
    }
}
