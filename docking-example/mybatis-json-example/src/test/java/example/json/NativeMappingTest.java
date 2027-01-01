package example.json;

import org.apache.ibatis.executor.result.ResultMapException;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.type.TypeHandlerRegistry;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 比较启用订单映射前后的 MyBatis 原生枚举和时间解析结果
 *
 * <p>类型：class；源文件：NativeMappingTest.java</p>
 * <p>创建时间：2027/01/02 00:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class NativeMappingTest {

    @Test
    void preservesNativeMappings() throws SQLException {
        final var source = OrderDatabase.source();
        try (final var connection = source.getConnection();
             final var statement = connection.createStatement()) {
            OrderDatabase.initialize(connection);
            statement.execute("SET TIME ZONE 'UTC'");
            verify(connection, new Configuration().getTypeHandlerRegistry());
            verify(connection, OrderDatabase.sessions(source).getConfiguration().getTypeHandlerRegistry());
        }
    }

    private static void verify(final Connection connection, final TypeHandlerRegistry registry) throws SQLException {
        final var states = registry.getTypeHandler(DayOfWeek.class);
        final var instants = registry.getTypeHandler(Instant.class);
        final var localTimes = registry.getTypeHandler(LocalDateTime.class);
        try (final var statement = connection.createStatement();
             final var rows = statement.executeQuery("""
                     SELECT state_code, event_at, local_time FROM mapping_probe ORDER BY id
                     """)) {
            assertEquals(6, rows.getMetaData().getScale(2));
            assertEquals(6, rows.getMetaData().getScale(3));
            assertTrue(rows.next());
            assertEquals("MONDAY", rows.getString(1));
            assertEquals(DayOfWeek.MONDAY, states.getResult(rows, 1));
            assertEquals(Instant.parse("2027-01-01T00:00:00.123456Z"), instants.getResult(rows, 2));
            assertEquals(LocalDateTime.parse("2027-01-01T08:00:00.123456"), localTimes.getResult(rows, 3));

            assertTrue(rows.next());
            assertEquals("UNKNOWN", rows.getString(1));
            final var error = assertThrows(ResultMapException.class, () -> states.getResult(rows, 1));
            assertInstanceOf(IllegalArgumentException.class, error.getCause());

            assertTrue(rows.next());
            assertNull(rows.getString(1));
            assertNull(states.getResult(rows, 1));
            assertNull(instants.getResult(rows, 2));
            assertNull(localTimes.getResult(rows, 3));
        }
    }
}
