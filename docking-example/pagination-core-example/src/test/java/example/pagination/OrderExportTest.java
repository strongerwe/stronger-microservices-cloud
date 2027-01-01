package example.pagination;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证无总数分批取数、Excel 文件回读及关闭失败时的发布边界
 *
 * <p>类型：class；源文件：OrderExportTest.java</p>
 * <p>创建时间：2027/01/01 00:40</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class OrderExportTest {

    private final OrderRepository repository = new OrderRepository(List.of(
            new Order(101, 1, "01", "02"), new Order(104, 1, "01", "01"),
            new Order(103, 1, "01", "02"), new Order(102, 1, "01", "01")));

    @Test
    void exportsExactBatchesAndReadsBackAfterClose(@TempDir final Path directory) throws IOException {
        final var destination = directory.resolve("orders.xlsx");
        final var sizes = new ArrayList<Integer>();
        final var closed = new AtomicBoolean();
        final var filter = new OrderQuery("01");
        final var rows = OrderExport.rows(filter, (query, spec) -> {
            assertSame(filter, query);
            final var batch = repository.readBatch(query, spec);
            sizes.add(batch.size());
            return batch;
        }).onClose(() -> {
            assertFalse(Files.exists(destination));
            closed.set(true);
        });
        assertTrue(sizes.isEmpty());
        OrderExport.write(destination, rows);
        assertTrue(closed.get());
        assertEquals(List.of(2, 2, 0), sizes);
        assertEquals(0, repository.countQueries());

        final var ids = new ArrayList<Integer>();
        try (final var input = Files.newInputStream(destination)) {
            final var report = ExcelIO.read(input, OrderExport.SCHEMA, ReadOptions.defaults(),
                    (row, number) -> null, batch -> batch.rows().forEach(row -> {
                        assertEquals("01", row.value().status);
                        ids.add(row.value().id);
                    }));
            assertEquals(ReadReport.Status.COMPLETED, report.status());
            assertEquals(4, report.acknowledgedRows());
        }
        assertEquals(List.of(104, 103, 102, 101), ids);
    }

    @Test
    void stopsAfterShortBatch() {
        final var calls = new ArrayList<Long>();
        try (final var rows = OrderExport.rows(null, (query, spec) -> {
            calls.add(spec.pageNo());
            return List.of(new Order(101, 1, "01", "02"));
        })) {
            assertEquals(1, rows.count());
        }
        assertEquals(List.of(1L), calls);
    }

    @Test
    void discardsStagedOutputWhenPageTwoFails(@TempDir final Path directory) {
        final var failure = new IllegalStateException("第二页读取失败");
        final var calls = new ArrayList<Long>();
        final var closed = new AtomicBoolean();
        final var rows = OrderExport.rows(null, (query, spec) -> {
            calls.add(spec.pageNo());
            if (spec.pageNo() == 2) {
                throw failure;
            }
            return repository.readBatch(query, spec);
        }).onClose(() -> closed.set(true));
        final var error = assertThrows(ExcelWriteException.class,
                () -> OrderExport.write(directory.resolve("orders.xlsx"), rows));
        assertEquals(ExcelWriteException.Stage.FETCH, error.stage());
        assertEquals(2, error.processedRows());
        assertSame(failure, error.getCause());
        assertEquals(List.of(1L, 2L), calls);
        assertEquals(0, repository.countQueries());
        assertTrue(closed.get());
        assertEmpty(directory);
    }

    @Test
    void doesNotPublishWhenSourceCloseFails(@TempDir final Path directory) {
        final var failure = new IllegalStateException("关闭数据源失败");
        final var rows = OrderExport.rows(null, repository::readBatch).onClose(() -> {
            throw failure;
        });
        final var error = assertThrows(IllegalStateException.class,
                () -> OrderExport.write(directory.resolve("orders.xlsx"), rows));
        assertSame(failure, error);
        assertEmpty(directory);
    }

    private static void assertEmpty(final Path directory) {
        try (final var files = Files.list(directory)) {
            assertEquals(0, files.count());
        } catch (final IOException ex) {
            fail(ex);
        }
    }
}
