package example.json;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.exceptions.PersistenceException;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 用独立 JDBC 连接检查注解、XML 和数据库实际存储的双向契约
 *
 * <p>类型：class；源文件：OrderMappingTest.java</p>
 * <p>创建时间：2027/01/02 00:06</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class OrderMappingTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final DataSource source = OrderDatabase.source();
    private final SqlTrace trace = new SqlTrace();
    private Connection jdbc;
    private SqlSessionFactory sessions;

    @BeforeEach
    void open() throws SQLException {
        jdbc = source.getConnection();
        OrderDatabase.initialize(jdbc);
        sessions = OrderDatabase.sessions(trace.observe(source));
    }

    @AfterEach
    void close() throws SQLException {
        jdbc.close();
        try (final var fresh = source.getConnection();
             final var tables = fresh.getMetaData().getTables(null, "PUBLIC", "DEMO_ORDER", null)) {
            assertFalse(tables.next(), "所有连接关闭后应释放示例库");
        }
    }

    @Test
    void schemaMatchesTheFixture() throws SQLException {
        try (final var statement = jdbc.createStatement();
             final var rows = statement.executeQuery("SELECT tags, reviewer_ids FROM demo_order")) {
            final var metadata = rows.getMetaData();
            for (int i = 1; i <= 2; i++) {
                assertEquals(java.sql.Types.VARCHAR, metadata.getColumnType(i));
                assertEquals(4096, metadata.getPrecision(i));
                assertEquals(java.sql.ResultSetMetaData.columnNullable, metadata.isNullable(i));
            }
        }
        try (final var keys = jdbc.getMetaData().getPrimaryKeys(null, "PUBLIC", "DEMO_STATUS")) {
            final var names = new java.util.HashSet<String>();
            while (keys.next()) {
                names.add(keys.getString("COLUMN_NAME"));
            }
            assertEquals(java.util.Set.of("SCOPE_ID", "CODE"), names);
        }
        try (final var statement = jdbc.createStatement();
             final var rows = statement.executeQuery("""
                     SELECT scope_id, COUNT(*), COUNT(DISTINCT status)
                     FROM demo_order GROUP BY scope_id ORDER BY scope_id
                     """)) {
            assertTrue(rows.next());
            assertEquals(100, rows.getInt(2));
            assertEquals(5, rows.getInt(3));
            assertTrue(rows.next());
            assertEquals(2L, rows.getLong(1));
            assertEquals(1, rows.getInt(2));
            assertFalse(rows.next());
        }
    }

    @Test
    void readsBaseMapperWritesThroughXmlAndConversely() throws Exception {
        assertFalse(sessions.getConfiguration().getTypeHandlerRegistry().hasTypeHandler(List.class));
        final var tags = List.of("01", "a,b", "01", "", "中文\"\\\n", "");
        final var ids = List.of(Long.MIN_VALUE, -1L, 0L, 7L, 7L, Long.MAX_VALUE);
        try (final var session = sessions.openSession(true)) {
            final var mapper = session.getMapper(OrderMapper.class);
            final var row = mapper.selectById(1L);
            assertEquals("[7]", row.note);
            assertEquals("internal", row.hostTags);
            row.tags = tags;
            row.reviewerIds = ids;
            row.hostTags = "changed";
            assertEquals(1, mapper.updateById(row));
            checkColumns(tags, ids);
            final var fromXml = mapper.find(1L, 1L);
            assertEquals(tags, fromXml.tags);
            assertEquals(ids, fromXml.reviewerIds);
            assertEquals("changed", fromXml.hostTags);
            assertEquals("[7]", fromXml.note);

            fromXml.tags = List.of("01", "a,b", "01", "");
            fromXml.reviewerIds = List.of(7L);
            assertEquals(1, mapper.replaceLists(fromXml));
            checkColumns(fromXml.tags, fromXml.reviewerIds);
            final var fromBase = mapper.selectById(1L);
            assertEquals(fromXml.tags, fromBase.tags);
            assertEquals(List.of(7L), fromBase.reviewerIds);
            assertEquals("changed", fromBase.hostTags);
            assertEquals("[7]", fromBase.note);
            assertNull(mapper.find(1L, 2L));

            seed(JSON.writeValueAsString(tags), "[-9223372036854775808,-1,0,7,7,9223372036854775807]");
            final var fromJdbc = mapper.selectById(1L);
            assertEquals(tags, fromJdbc.tags);
            assertEquals(ids, fromJdbc.reviewerIds);
        }
        try (final var statement = jdbc.createStatement();
             final var rows = statement.executeQuery("SELECT host_tags FROM demo_order WHERE id = 1")) {
            assertTrue(rows.next());
            assertEquals("host:changed", rows.getString(1));
        }
    }

    @Test
    void distinguishesSqlNullEmptyArrayAndOmittedColumn() throws Exception {
        try (final var session = sessions.openSession(true)) {
            final var mapper = session.getMapper(OrderMapper.class);
            seed(null, "[]");
            final var row = mapper.find(1L, 1L);
            assertNull(row.tags);
            assertEquals(List.of(), row.reviewerIds);
            seed("[]", null);
            final var swapped = mapper.selectById(1L);
            assertEquals(List.of(), swapped.tags);
            assertNull(swapped.reviewerIds);

            seed(" [\"01\",\"a,b\",\"01\",\"\"] ", "[7]");
            final var original = mapper.find(1L, 1L);
            assertEquals(List.of("01", "a,b", "01", ""), original.tags);
            assertEquals(List.of(7L), original.reviewerIds);
            final var patch = new OrderRow();
            patch.id = 1L;
            patch.note = "note only";
            assertEquals(1, mapper.updateById(patch));
            final var update = trace.calls.getLast().sql;
            assertFalse(update.contains("tags"));
            assertFalse(update.contains("reviewer_ids"));
            checkColumns(original.tags, original.reviewerIds);

            row.tags = List.of();
            row.reviewerIds = null;
            assertEquals(1, mapper.replaceLists(row));
            checkColumns(List.of(), null);
            row.tags = null;
            row.reviewerIds = List.of();
            assertEquals(1, mapper.replaceLists(row));
            checkColumns(null, List.of());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rejectsBadDataWithoutRetryOrLeak(final boolean xml) throws Exception {
        final var root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        final var capture = new ListAppender<ILoggingEvent>();
        capture.start();
        root.addAppender(capture);
        try {
            for (final String text : List.of(" ", "null", "{}", "[] []", "[1,", "[null]", "[[1]]",
                    "[\"7\"]", "[7.0]", "[1e3]", "[true]", "[9223372036854775808]",
                    "[-9223372036854775809]", "[7,\"PRIVATE_MARK\"]", "[7,PRIVATE_MARK]")) {
                seed("[\"01\"]", text);
                final String error = failedRead(xml);
                assertTrue(error.contains("读取 reviewer_ids"));
                assertTrue(error.contains("List<Long>"));
                if (text.contains("PRIVATE_MARK")) {
                    assertTrue(error.contains("下标 1"));
                } else if (text.equals("null") || text.equals("{}") || text.equals("[] []")) {
                    assertTrue(error.contains("根节点"));
                }
            }
            seed("[1]", "[7]");
            assertTrue(failedRead(xml).contains("读取 tags"));

            seed("[\"saved\"]", "[7]");
            for (final List<?> invalid : List.of(List.of(7L, "PRIVATE_MARK"), java.util.Arrays.asList(7L, null))) {
                failedWrite(xml, invalid);
                try (final var connection = source.getConnection();
                     final var statement = connection.createStatement();
                     final var row = statement.executeQuery("SELECT tags, reviewer_ids FROM demo_order WHERE id=1")) {
                    assertTrue(row.next());
                    assertEquals("[\"saved\"]", row.getString(1));
                    assertEquals("[7]", row.getString(2));
                }
            }
            try (final var session = sessions.openSession(true)) {
                final var mapper = session.getMapper(OrderMapper.class);
                final var row = mapper.find(1L, 1L);
                assertEquals(List.of(7L), row.reviewerIds);
                row.reviewerIds = List.of(11L, 12L);
                assertEquals(1, mapper.replaceLists(row));
                assertEquals(row.reviewerIds, mapper.selectById(1L).reviewerIds);
            }
            for (final var event : capture.list) {
                final var throwable = event.getThrowableProxy();
                assertSanitized(event.getFormattedMessage() + (throwable == null ? ""
                        : ch.qos.logback.classic.spi.ThrowableProxyUtil.asString(throwable)));
            }
        } finally {
            root.detachAppender(capture);
            capture.stop();
        }
    }

    private String failedRead(final boolean xml) {
        trace.calls.clear();
        try (final var session = sessions.openSession()) {
            final var mapper = session.getMapper(OrderMapper.class);
            final var error = assertThrows(PersistenceException.class,
                    xml ? () -> mapper.find(1L, 1L) : () -> mapper.selectById(1L));
            assertEquals(1, trace.calls.size());
            session.rollback();
            return diagnostic(error);
        }
    }

    @SuppressWarnings("unchecked")
    private void failedWrite(final boolean xml, final List<?> invalid) {
        final var order = new OrderRow();
        order.id = 1L;
        order.scopeId = 1L;
        order.tags = List.of("PRIVATE_MARK");
        order.reviewerIds = (List<Long>) invalid; // 模拟调用方绕过泛型检查。
        trace.calls.clear();
        try (final var session = sessions.openSession()) {
            final var mapper = session.getMapper(OrderMapper.class);
            final var error = assertThrows(PersistenceException.class,
                    xml ? () -> mapper.replaceLists(order) : () -> mapper.updateById(order));
            final String message = diagnostic(error);
            assertTrue(message.contains(xml ? "写入 JDBC 2" : "写入 JDBC 3"));
            assertTrue(message.contains("下标 1"));
            assertTrue(message.contains("List<Long>"));
            assertTrue(trace.calls.isEmpty());
            session.rollback();
        }
    }

    // 遍历 MyBatis 包装的原因链和抑制异常，不能只检查最外层消息。
    private static String diagnostic(final Exception error) {
        final var out = new StringWriter();
        error.printStackTrace(new PrintWriter(out));
        final String detail = out.toString();
        assertSanitized(detail);
        return detail;
    }

    private static void assertSanitized(final String detail) {
        assertFalse(detail.contains("PRIVATE_MARK"));
        assertFalse(detail.contains("[Source:"));
        assertFalse(detail.contains("JsonParseException"));
        assertFalse(detail.contains("9223372036854775808"));
    }

    private void seed(final String tags, final String ids) throws SQLException {
        try (final var statement = jdbc.prepareStatement("UPDATE demo_order SET tags=?, reviewer_ids=? WHERE id=1")) {
            statement.setString(1, tags);
            statement.setString(2, ids);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private void checkColumns(final List<String> tags, final List<Long> ids) throws Exception {
        try (final var statement = jdbc.createStatement();
             final var rows = statement.executeQuery("SELECT tags, reviewer_ids FROM demo_order WHERE id=1")) {
            assertTrue(rows.next());
            for (int i = 1; i <= 2; i++) {
                final List<?> expected = i == 1 ? tags : ids;
                final String raw = rows.getString(i);
                assertEquals(expected == null, rows.wasNull());
                if (expected != null) {
                    assertEquals(JSON.readTree(JSON.writeValueAsString(expected)), JSON.readTree(raw));
                    if (expected.isEmpty()) {
                        assertEquals("[]", raw);
                    }
                }
            }
        }
    }
}
