package io.stronger.mybatis.json;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.executor.result.ResultMapException;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.TypeException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证列表处理器的 JDBC 入口、严格类型、绑定时机和失败隔离
 *
 * <p>类型：class；源文件：JsonListTypeHandlerTest.java</p>
 * <p>创建时间：2027/01/02 00:03</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class JsonListTypeHandlerTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static Stream<Arguments> cases() {
        return Stream.of(
                Arguments.of(new StringListJsonTypeHandler(), " \n[\"01\",\"a,b\",\"01\",\"\",\"中\\\"\\\\\\n\",\"\"] ",
                        List.of("01", "a,b", "01", "", "中\"\\\n", ""), "[\"ok\",1]"),
                Arguments.of(new LongListJsonTypeHandler(), "\t[-9223372036854775808,-1,0,7,7,9223372036854775807]",
                        List.of(Long.MIN_VALUE, -1L, 0L, 7L, 7L, Long.MAX_VALUE), "[7,\"7\"]"),
                Arguments.of(new LongListJsonTypeHandler(), "[7]", List.of(7L), "[7,1e3]"));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void readsAllEntrypointsAndBindsOnlyCompleteValues(final BaseTypeHandler<List<?>> handler, final String input,
                                                       final List<?> expected, final String invalid) throws Exception {
        assertEquals(List.class, handler.getRawType());
        assertNull(handler.getResult(source(ResultSet.class, "col", null), "col"));
        assertEquals(List.of(), handler.getResult(source(ResultSet.class, 2, "[]"), 2));
        assertEquals(expected, handler.getResult(source(ResultSet.class, "col", input), "col"));
        assertEquals(expected, handler.getResult(source(ResultSet.class, 2, input), 2));
        assertEquals(expected, handler.getResult(source(CallableStatement.class, 3, input), 3));

        final var calls = new ArrayList<Object>();
        final var statement = capture(calls);
        handler.setParameter(statement, 4, null, JdbcType.VARCHAR);
        handler.setParameter(statement, 4, List.of(), JdbcType.VARCHAR);
        handler.setParameter(statement, 4, expected, JdbcType.VARCHAR);
        assertEquals(3, calls.size());
        assertEquals(Types.VARCHAR, calls.get(0));
        assertEquals("[]", calls.get(1));
        assertEquals(JSON.readTree(input), JSON.readTree((String) calls.get(2)));

        final var failure = assertThrows(ResultMapException.class,
                () -> handler.getResult(source(CallableStatement.class, 3, invalid), 3));
        assertTrue(failure.getMessage().contains("JDBC 3"));
        assertTrue(failure.getMessage().contains("下标 1"));
        assertEquals(expected, handler.getResult(source(ResultSet.class, 2, input), 2));
    }

    static Stream<Arguments> badReads() {
        final var strings = new StringListJsonTypeHandler();
        final var longs = new LongListJsonTypeHandler();
        return Stream.concat(
                Stream.of("", " ", "null", "{}", "1", "[null]", "[[1]]", "[{}]", "[] []", "[] trailing",
                                "[", "[1,", "[1,]", "[true]", "[\"7\"]", "[7.0]", "[1e3]", "[01]", "[+1]",
                                "[9223372036854775808]", "[-9223372036854775809]", "[1,\"MARKER\"]")
                        .map(value -> Arguments.of(longs, value)),
                Stream.of("[1]", "[null]", "[\"ok\",false]", "[\"MARKER\"", "[\"MARKER\\z\"]")
                        .map(value -> Arguments.of(strings, value)));
    }

    @ParameterizedTest
    @MethodSource("badReads")
    void rejectsInvalidTextWithoutExposingInput(final BaseTypeHandler<?> handler, final String value) {
        final var failure = assertThrows(ResultMapException.class,
                () -> handler.getResult(source(ResultSet.class, "col", value), "col"));
        final var cause = assertInstanceOf(SQLException.class, failure.getCause());
        assertTrue(cause.getMessage().contains("读取 col"));
        assertFalse(cause.getMessage().contains("MARKER"));
        assertNull(cause.getCause());
        assertEquals(0, cause.getSuppressed().length);
    }

    static Stream<Arguments> badWrites() {
        return Stream.of(
                Arguments.of(new LongListJsonTypeHandler(), List.of(7L, 8)),
                Arguments.of(new LongListJsonTypeHandler(), List.of(7L, "MARKER")),
                Arguments.of(new LongListJsonTypeHandler(), Arrays.asList(7L, null)),
                Arguments.of(new StringListJsonTypeHandler(), List.of("MARKER", 8L)),
                Arguments.of(new StringListJsonTypeHandler(), Arrays.asList("MARKER", null)));
    }

    @ParameterizedTest
    @MethodSource("badWrites")
    void failureDoesNotBindOrRetainElements(final BaseTypeHandler<List<?>> handler, final List<?> value)
            throws SQLException {
        final var calls = new ArrayList<Object>();
        final var statement = capture(calls);
        final var failure = assertThrows(TypeException.class,
                () -> handler.setParameter(statement, 4, value, JdbcType.VARCHAR));
        assertTrue(failure.getMessage().contains("写入 JDBC 4"));
        assertTrue(failure.getMessage().contains("下标 1"));
        assertFalse(failure.getMessage().contains("MARKER"));
        assertTrue(calls.isEmpty());
        handler.setParameter(statement, 4, List.of(), JdbcType.VARCHAR);
        assertEquals(List.of("[]"), calls);
    }

    // 仅允许本次读取或绑定。额外的关闭、重试和事务操作都会令测试失败。
    private static <T> T source(final Class<T> type, final Object key, final String value) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    assertEquals("getString", method.getName());
                    assertEquals(key, args[0]);
                    return value;
                }));
    }

    private static PreparedStatement capture(final List<Object> calls) {
        return (PreparedStatement) Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> {
                    assertEquals(args[1] instanceof String ? "setString" : "setNull", method.getName());
                    assertEquals(4, args[0]);
                    calls.add(args[1]);
                    return null;
                });
    }
}
