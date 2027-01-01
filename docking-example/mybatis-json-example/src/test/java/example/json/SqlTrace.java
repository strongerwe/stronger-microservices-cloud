package example.json;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * 仅在测试中观察插件改写后的 JDBC 执行、绑定参数及消费行数
 *
 * <p>类型：class；源文件：SqlTrace.java</p>
 * <p>创建时间：2027/01/02 00:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
final class SqlTrace {

    final List<Execution> calls = new ArrayList<>();

    /**
     * @param source 使用真实 H2 连接的示例数据源
     * @return 仅包装 JDBC 调用的测试数据源
     */
    DataSource observe(final DataSource source) {
        return proxy(DataSource.class, (unused, method, args) -> {
            final var result = invoke(source, method, args);
            if (result instanceof Connection jdbc) {
                return proxy(Connection.class, (ignored, operation, values) -> {
                    final var statement = invoke(jdbc, operation, values);
                    if (statement instanceof PreparedStatement prepared) {
                        return observe(prepared, (String) values[0]);
                    }
                    return statement;
                });
            }
            return result;
        });
    }

    private PreparedStatement observe(final PreparedStatement prepared, final String sql) {
        final var parameters = new TreeMap<Integer, Object>();
        return proxy(PreparedStatement.class, (unused, method, args) -> {
            final String name = method.getName();
            if (name.startsWith("set") && args != null && args.length >= 2 && args[0] instanceof Integer index) {
                parameters.put(index, args[1]);
            }
            if (name.equals("execute") || name.equals("executeQuery") || name.equals("executeUpdate")) {
                calls.add(new Execution(sql, new ArrayList<>(parameters.values())));
            }
            final var result = invoke(prepared, method, args);
            if (result instanceof ResultSet rows) {
                final var call = calls.getLast();
                return proxy(ResultSet.class, (ignored, operation, values) -> {
                    final var value = invoke(rows, operation, values);
                    if (operation.getName().equals("next") && Boolean.TRUE.equals(value)) {
                        call.rows++;
                    }
                    return value;
                });
            }
            return result;
        });
    }

    private static Object invoke(final Object target, final Method method, final Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (final InvocationTargetException ex) {
            throw ex.getCause();
        }
    }

    private static <T> T proxy(final Class<T> type, final java.lang.reflect.InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    /**
     * 保存一条测试语句的实际执行参数及已读取行数
     *
     * <p>类型：class；源文件：SqlTrace.java</p>
     * <p>创建时间：2027/01/02 00:05</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    static final class Execution {
        final String sql;
        final List<Object> parameters;
        int rows;

        private Execution(final String sql, final List<Object> parameters) {
            this.sql = sql.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
            this.parameters = parameters;
        }

        @Override
        public String toString() {
            return sql + " " + parameters + " rows=" + rows;
        }
    }
}
