package io.stronger.excel;

import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.exception.ExcelWriteException.Stage;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.util.TempFile;
import org.apache.poi.util.TempFileCreationStrategy;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 逐行消费数据并在工作簿完整写出和清理后返回
 *
 * <p>类型：class；源文件：ExcelWriter.java</p>
 * <p>创建时间：2026/12/31 15:57</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class ExcelWriter<T> {

    private static final int MAX_ROWS = 100_000;

    private final ExcelSchema<T> schema;
    private Stage stage = Stage.WORKBOOK;
    private int processed;

    ExcelWriter(final ExcelSchema<T> schema) {
        this.schema = schema;
    }

    void write(final OutputStream output, final Iterator<T> rows) {
        write(output, rows, () -> new SXSSFWorkbook(100));
    }

    void write(final OutputStream output, final Iterator<T> rows, final Supplier<SXSSFWorkbook> factory) {
        try (final var files = new SheetFiles(); final var book = factory.get()) {
            // 只在建表时跟踪本次 SXSSF 文件，不改变业务迭代器所在的临时文件策略。
            final var sheet = TempFile.withStrategy(files, () -> {
                final var business = book.createSheet(schema.sheetName());
                if (schema.hasDropdown()) {
                    WorkbookLayout.writeOptions(book, business, schema, MAX_ROWS);
                }
                return business;
            });
            final Row header = sheet.createRow(0);
            for (int i = 0; i < schema.columns().size(); i++) {
                header.createCell(i).setCellValue(schema.columns().get(i).name());
            }
            stage = Stage.FETCH;
            while (rows.hasNext()) {
                if (processed == MAX_ROWS) {
                    stage = Stage.ROW_LIMIT;
                    throw new IllegalArgumentException("导出行数超过上限");
                }
                final T value = Objects.requireNonNull(rows.next(), "导出行不能为空");
                stage = Stage.WRITE;
                final Row row = sheet.createRow(processed + 1);
                for (int i = 0; i < schema.columns().size(); i++) {
                    stage = Stage.CONVERT;
                    final var column = schema.columns().get(i);
                    final Object data = column.getter().apply(value);
                    if (column.group() != null) {
                        final var texts = column.group().encode().apply((String) data);
                        if (texts.size() != column.group().headers().size()) {
                            throw new IllegalArgumentException("转换结果与列数不匹配");
                        }
                        for (int j = 0; j < texts.size(); j++) {
                            if (texts.get(j) != null) {
                                row.createCell(i + j).setCellValue(texts.get(j));
                            }
                        }
                        i += texts.size() - 1;
                    } else if (data != null) {
                        final var cell = row.createCell(i);
                        switch (data) {
                            case String text -> cell.setCellValue(text);
                            case Integer number -> cell.setCellValue(number.doubleValue());
                            case Boolean flag -> cell.setCellValue(flag);
                            default -> throw new IllegalArgumentException("不支持的列类型");
                        }
                    }
                }
                processed++;
                stage = Stage.FETCH;
            }
            stage = Stage.WRITE;
            // 仅将空白模板保留在内存中，工作表数据仍由 SXSSF 分段落盘。
            book.writeAvoidingTempFiles(output);
            stage = Stage.CLEANUP;
        } catch (final Exception failure) {
            throw new ExcelWriteException(stage, processed, failure);
        }
    }

    /**
     * 在工作簿关闭后复查并清理本次建表创建的临时资源
     *
     * <p>类型：class；源文件：ExcelWriter.java</p>
     * <p>创建时间：2026/12/31 15:57</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    private static final class SheetFiles implements TempFileCreationStrategy, AutoCloseable {

        private final List<Path> paths = new ArrayList<>();

        @Override
        public File createTempFile(final String prefix, final String suffix) throws IOException {
            final Path path = Files.createTempFile(prefix, suffix);
            paths.add(path);
            return path.toFile();
        }

        @Override
        public File createTempDirectory(final String prefix) throws IOException {
            final Path path = Files.createTempDirectory(prefix);
            paths.add(path);
            return path.toFile();
        }

        @Override
        public void close() throws IOException {
            IOException failure = null;
            for (final var path : paths.reversed()) {
                try {
                    Files.deleteIfExists(path);
                } catch (final IOException problem) {
                    if (failure == null) {
                        failure = problem;
                    } else {
                        failure.addSuppressed(problem);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }
}
