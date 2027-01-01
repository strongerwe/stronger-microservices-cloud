package example.mybatis;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 JDBC 免计数批次、文件回读及中途故障的资源清理
 *
 * <p>类型：class；源文件：OrderExportTest.java</p>
 * <p>创建时间：2027/01/01 09:37</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class OrderExportTest {

    private static final OrderQuery FOUR = new OrderQuery("01", 104L);
    private final SqlTrace trace = new SqlTrace();
    private final SqlSessionFactory sessions = OrderDatabase.sessions(
            trace.observe(OrderDatabase.dataSource()), OrderDatabase.plugins(1));

    @Test
    void readsTwoFullBatchesAndAnEmptyBatchWithoutCounting(@TempDir final Path directory)
            throws IOException, SQLException {
        final var target = directory.resolve("orders.xlsx");
        OrderExport.write(sessions, FOUR, target);
        assertTrue(trace.closed());
        assertEquals(List.of(2, 2, 0), trace.calls.stream().map(call -> call.rows).toList());
        assertEquals(List.of("01", 104L, 2L), trace.calls.getFirst().parameters);
        assertEquals(List.of("01", 104L, 2L, 2L), trace.calls.get(1).parameters);
        assertEquals(List.of("01", 104L, 2L, 4L), trace.calls.getLast().parameters);
        assertBoundedReadsOnly();

        final var ids = new ArrayList<String>();
        try (final var input = Files.newInputStream(target)) {
            final var report = ExcelIO.read(input, OrderExport.SCHEMA, ReadOptions.defaults(),
                    (row, number) -> null, batch -> batch.rows().forEach(row -> {
                        assertEquals("01", row.value().status);
                        ids.add(row.value().id);
                    }));
            assertEquals(ReadReport.Status.COMPLETED, report.status());
            assertEquals(4, report.acknowledgedRows());
        }
        assertEquals(List.of("104", "103", "102", "101"), ids);
    }

    @Test
    void shortBatchStopsWithoutExtraRead(@TempDir final Path directory) throws IOException, SQLException {
        OrderExport.write(sessions, new OrderQuery("01", 103L), directory.resolve("short.xlsx"));
        assertEquals(List.of(2, 1), trace.calls.stream().map(call -> call.rows).toList());
        assertBoundedReadsOnly();
        assertTrue(trace.closed());
    }

    @Test
    void secondJdbcReadFailsWithoutPublishingOrReadingAgain(@TempDir final Path directory) throws SQLException, IOException {
        trace.failAt(2);
        final var failure = assertThrows(ExcelWriteException.class, () ->
                OrderExport.write(sessions, FOUR, directory.resolve("failed.xlsx")));
        assertEquals(ExcelWriteException.Stage.FETCH, failure.stage());
        assertEquals(2, failure.processedRows());
        Throwable cause = failure;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        assertSame(trace.failure, cause);
        assertEquals(2, trace.calls.size());
        assertEquals(2, trace.calls.getFirst().rows);
        assertBoundedReadsOnly();
        assertTrue(trace.closed());
        try (final var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    private void assertBoundedReadsOnly() {
        for (final var call : trace.calls) {
            assertFalse(call.sql.contains("count("), call::toString);
            assertTrue(call.sql.contains("scope_id = 1"), call::toString);
            assertTrue(call.sql.contains("order by create_time desc, id desc limit ?"), call::toString);
        }
    }
}
