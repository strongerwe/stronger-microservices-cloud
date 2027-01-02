package example.starter;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * 用独立内存库记录 Spring Boot 应用实际提交给 JDBC 的语句、参数与读取行数
 *
 * <p>类型：class；源文件：SqlTrace.java</p>
 * <p>创建时间：2027/01/02 12:01</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
public final class SqlTrace {

    public final List<Execution> calls = new ArrayList<>();
    final SQLException failure = new SQLException("模拟第二批取行失败");
    private int failAt;
    private Connection connection;

    /**
     * 在独立数据库中执行一组断言，关闭上下文后释放数据。
     *
     * @param script 初始化脚本的类路径
     * @param run    注册业务配置并运行测试的回调
     */
    public void withDatabase(final String script, final Consumer<ApplicationContextRunner> run) {
        final var db = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.H2).addScript(script).build();
        try {
            run.accept(new ApplicationContextRunner()
                    .withBean("source", DataSource.class, () -> observe(db))
                    .withPropertyValues("spring.sql.init.mode=never", "mybatis-plus.global-config.banner=false"));
        } finally {
            db.shutdown();
        }
    }

    /** 在指定的执行序号注入数据库故障。 */
    void failAt(final int number) {
        failAt = number;
    }

    boolean closed() throws SQLException {
        return connection != null && connection.isClosed();
    }

    /**
     * @param source 使用真实 H2 连接的示例数据源
     * @return 仅包装 JDBC 调用的测试数据源
     */
    private DataSource observe(final DataSource source) {
        return proxy(DataSource.class, (unused, method, args) -> {
            final var result = invoke(source, method, args);
            if (result instanceof Connection jdbc) {
                connection = jdbc;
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
                if (calls.size() == failAt) {
                    throw failure;
                }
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
     * 保留一条测试语句的参数快照与实际读取行数
     *
     * <p>类型：class；源文件：SqlTrace.java</p>
     * <p>创建时间：2027/01/02 12:01</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    public static final class Execution {
        public final String sql;
        public final List<Object> parameters;
        public int rows;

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
