package io.stronger.excel;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.exception.ExcelReadException.BatchInfo;
import io.stronger.excel.exception.ExcelReadException.Delivery;
import io.stronger.excel.exception.ExcelReadException.Stage;
import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ReadReport.Reason;
import io.stronger.excel.model.ValidationError;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.usermodel.XSSFRelation;
import org.xml.sax.InputSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 管理一次导入的限长暂存、批次交付和进度快照
 *
 * <p>类型：class；源文件：ImportSession.java</p>
 * <p>创建时间：2026/12/31 15:56</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class ImportSession<T> {

    private static final int MAX_BYTES = 32 * 1024 * 1024;

    private final ExcelSchema<T> schema;
    private final ReadOptions options;
    private final BiFunction<T, Integer, ValidationError> validator;
    private final Consumer<ExcelBatch<T>> consumer;
    private final List<ExcelBatch.Row<T>> pending = new ArrayList<>();
    private final List<ReadReport.RowError> errors = new ArrayList<>();
    private Stage stage = Stage.INPUT;
    private Reason reason;
    private int valid;
    private int acknowledged;
    private int batches;
    private Integer lastConfirmed;
    private int firstRow;
    private int lastRow;

    ImportSession(final ExcelSchema<T> schema, final ReadOptions options,
                  final BiFunction<T, Integer, ValidationError> validator, final Consumer<ExcelBatch<T>> consumer) {
        this.schema = schema;
        this.options = options;
        this.validator = validator;
        this.consumer = consumer;
    }

    ReadReport read(final InputStream input) {
        try {
            final Path file = Files.createTempFile("stronger-excel-", ".xlsx");
            try (AutoCloseable cleanup = () -> Files.deleteIfExists(file)) {
                copyInput(input, file);
                stage = Stage.FORMAT;
                try (final var pkg = OPCPackage.open(file.toFile(), PackageAccess.READ)) {
                    parse(pkg);
                    stage = Stage.CLEANUP;
                }
            }
            // 只有正常结束才处理尾批，限额或解析失败不能触发额外交付。
            if (reason == null) {
                finishBatch();
            }
            return snapshot(reason == null ? Reason.END_OF_FILE : reason);
        } catch (final Exception cause) {
            final var batch = firstRow == 0 ? null : new BatchInfo(batches + 1, firstRow, lastRow,
                    stage == Stage.CONSUME ? Delivery.UNKNOWN : Delivery.NOT_DELIVERED);
            throw new ExcelReadException(stage, snapshot(Reason.FAILURE), batch, cause);
        }
    }

    private void copyInput(final InputStream input, final Path file) throws IOException {
        try (final var out = Files.newOutputStream(file)) {
            final byte[] buffer = new byte[8192];
            int remaining = MAX_BYTES;
            while (remaining > 0) {
                final int n = input.read(buffer, 0, Math.min(buffer.length, remaining));
                if (n < 0) {
                    return;
                }
                out.write(buffer, 0, n);
                remaining -= n;
            }
            if (input.read() != -1) {
                stage = Stage.INPUT_LIMIT;
                throw new IOException("输入超过 32 MiB");
            }
        }
    }

    private void parse(final OPCPackage pkg) throws Exception {
        final var workbooks = pkg.getPartsByContentType(XSSFRelation.WORKBOOK.getContentType());
        if (workbooks.size() != 1) {
            throw new IOException("需要 XLSX 工作簿");
        }
        final var reader = new XSSFReader(pkg);
        reader.setUseReadOnlySharedStringsTable(true);
        try (final var in = WorkbookLayout.businessSheet(workbooks.getFirst(), schema).getInputStream()) {
            final var xml = XMLHelper.newXMLReader();
            final var handler = new SheetHandler<>(schema, reader.getSharedStringsTable(), this);
            xml.setContentHandler(handler);
            xml.setErrorHandler(handler);
            try {
                xml.parse(new InputSource(in));
            } catch (final SheetHandler.Stop stop) {
                // SAX 没有普通的提前返回接口。仅处理本次有意停止，其他错误向外传播。
                if (reason == null) {
                    throw stop;
                }
            }
            stage = Stage.CLEANUP;
        }
    }

    boolean withinLimit(final int row) {
        if (row - 1 > options.maxRows()) {
            reason = Reason.ROW_LIMIT;
            return false;
        }
        return true;
    }

    boolean accept(final int number, final Object[] values, final ValidationError conversion) {
        if (firstRow == 0) {
            firstRow = number;
        }
        lastRow = number;
        ValidationError problem = conversion;
        if (problem == null) {
            stage = Stage.MAPPING;
            problem = schema.convert(values);
        }
        if (problem == null) {
            final T row = schema.newRow();
            for (int i = 0; i < values.length; i++) {
                schema.columns().get(i).assign(row, values[i]);
            }
            stage = Stage.VALIDATE;
            problem = validator.apply(row, number);
            if (problem == null) {
                pending.add(new ExcelBatch.Row<>(number, row));
                valid++;
            }
        }
        if (problem != null) {
            errors.add(new ReadReport.RowError(number, schema.columnNumber(problem.column()), problem));
        }
        stage = Stage.FORMAT;
        if (errors.size() == options.maxErrors()) {
            reason = Reason.ERROR_LIMIT;
        } else if (pending.size() + errors.size() == options.batchSize()) {
            finishBatch();
        }
        return reason == null;
    }

    private void finishBatch() {
        if (!errors.isEmpty()) {
            reason = Reason.INVALID_ROWS;
        } else if (!pending.isEmpty()) {
            stage = Stage.CONSUME;
            consumer.accept(new ExcelBatch<>(batches + 1, pending));
            acknowledged += pending.size();
            batches++;
            lastConfirmed = lastRow;
            firstRow = 0;
            pending.clear();
            stage = Stage.FORMAT;
        }
    }

    private ReadReport snapshot(final Reason stop) {
        return new ReadReport(stop, valid + errors.size(), valid, batches, acknowledged, lastConfirmed, errors);
    }
}
