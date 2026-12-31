package io.stronger.excel.spring;

import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Iterator;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 按显式模型读写 XLSX，调用方负责关闭输入、输出和数据游标
 *
 * <p>类型：interface；源文件：StrongerExcel.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public interface StrongerExcel {

    /**
     * 按 {@link ReadOptions#defaults()} 分批导入 XLSX。含错误行的批次不会交给消费者。
     *
     * @param input     XLSX 输入流，由调用方关闭
     * @param model     声明工作表和列映射的模型类
     * @param validator 行校验器，接收转换后的行对象和从 1 开始的工作表行号，通过时返回 {@code null}
     * @param consumer  同步处理整批有效行的回调，正常返回后才确认该批次
     * @param <T>       导入后的行类型
     * @return 包含停止原因、已确认进度和行错误的导入报告
     * @throws io.stronger.excel.exception.ExcelReadException 文件读取、行映射、校验或批次处理发生异常
     */
    default <T> ReadReport read(final InputStream input, final Class<T> model,
                                final BiFunction<T, Integer, ValidationError> validator,
                                final Consumer<ExcelBatch<T>> consumer) {
        return read(input, model, ReadOptions.defaults(), validator, consumer);
    }

    /**
     * 按本次指定的限额分批导入 XLSX。消费者抛出异常时，本批的保存结果需由调用方核实。
     *
     * @param input     XLSX 输入流，由调用方关闭
     * @param model     声明工作表和列映射的模型类
     * @param options   本次导入的批大小、表头后物理行数上限和错误行数上限
     * @param validator 行校验器，接收转换后的行对象和从 1 开始的工作表行号，通过时返回 {@code null}
     * @param consumer  同步处理整批有效行的回调，正常返回后才确认该批次
     * @param <T>       导入后的行类型
     * @return 包含停止原因、已确认进度和行错误的导入报告
     * @throws io.stronger.excel.exception.ExcelReadException 文件读取、行映射、校验或批次处理发生异常
     */
    <T> ReadReport read(final InputStream input, final Class<T> model, final ReadOptions options,
                       final BiFunction<T, Integer, ValidationError> validator,
                       final Consumer<ExcelBatch<T>> consumer);

    /**
     * 按迭代顺序逐行写出 XLSX。写出失败时应丢弃本次输出。
     *
     * @param output XLSX 输出流，由调用方关闭
     * @param model  定义导出列及字典转换规则的模型类
     * @param rows   待导出的行迭代器，底层游标或数据流由调用方关闭
     * @param <T>    迭代器中的行类型
     * @throws io.stronger.excel.exception.ExcelWriteException 取数、转换、写出失败或超过导出行数上限
     */
    <T> void write(final OutputStream output, final Class<T> model, final Iterator<T> rows);

    /**
     * 生成不含业务数据的 XLSX 模板。声明了下拉列时，仍会加载并写入完整候选。
     *
     * @param output 模板输出流，由调用方关闭
     * @param model  声明工作表、表头和字典来源的模型类
     * @param <T>    模板对应的行类型
     * @throws io.stronger.excel.exception.ExcelWriteException 模板生成或写出失败
     */
    default <T> void writeTemplate(final OutputStream output, final Class<T> model) {
        write(output, model, Collections.emptyIterator());
    }
}
