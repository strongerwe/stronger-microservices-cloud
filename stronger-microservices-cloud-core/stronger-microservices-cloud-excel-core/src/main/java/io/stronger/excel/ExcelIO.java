package io.stronger.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 读写单工作表 XLSX，外部流和查询游标由调用方关闭
 *
 * <p>类型：class；源文件：ExcelIO.java</p>
 * <p>创建时间：2026/12/31 15:56</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelIO {

    private ExcelIO() {
    }

    /**
     * 验证器接收行对象与原行号，返回 null 表示通过。消费者正常返回后才确认本批。
     * @throws ExcelReadException 输入、格式、回调执行或资源释放失败
     */
    public static <T> ReadReport read(final InputStream input, final ExcelSchema<T> schema,
                                      final ReadOptions options,
                                      final BiFunction<T, Integer, ValidationError> validator,
                                      final Consumer<ExcelBatch<T>> consumer) {
        final var session = new ImportSession<>(Objects.requireNonNull(schema), Objects.requireNonNull(options),
                Objects.requireNonNull(validator), Objects.requireNonNull(consumer));
        return session.read(Objects.requireNonNull(input));
    }

    /**
     * 按迭代顺序取数，成功后由应用关闭和发布输出，失败时应丢弃本次输出。
     * @throws ExcelWriteException 数据源、转换、写出或清理失败
     */
    public static <T> void write(final OutputStream output, final ExcelSchema<T> schema,
                                 final Iterator<T> rows) {
        new ExcelWriter<>(Objects.requireNonNull(schema)).write(Objects.requireNonNull(output),
                Objects.requireNonNull(rows));
    }
}
