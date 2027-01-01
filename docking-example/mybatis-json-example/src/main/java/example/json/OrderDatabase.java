package example.json;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

/**
 * 为每次演示创建独立的 H2 内存库和宿主分页插件
 *
 * <p>类型：class；源文件：OrderDatabase.java</p>
 * <p>创建时间：2027/01/02 00:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
final class OrderDatabase {

    private OrderDatabase() {
    }

    /** @return 同一数据源下的会话共享数据，最后一个连接关闭时释放内存库 */
    static DataSource source() {
        final var source = new UnpooledDataSource();
        source.setDriver("org.h2.Driver");
        source.setUrl("jdbc:h2:mem:" + UUID.randomUUID());
        return source;
    }

    /**
     * @param connection 示例期间保持打开的连接，由调用方关闭
     * @throws SQLException 建表或写入样本失败
     */
    static void initialize(final Connection connection) throws SQLException {
        try (final var statement = connection.createStatement()) {
            statement.execute("RUNSCRIPT FROM 'classpath:orders.sql'");
        }
    }

    /**
     * @param source 已初始化的示例数据源
     * @return 仅使用字段和 XML 显式映射列表的会话工厂
     */
    static SqlSessionFactory sessions(final DataSource source) {
        final var config = new MybatisConfiguration(new Environment("orders", new JdbcTransactionFactory(), source));
        config.setLocalCacheScope(LocalCacheScope.STATEMENT);
        final var plugins = new MybatisPlusInterceptor();
        plugins.addInnerInterceptor(new PaginationInnerInterceptor(DbType.H2));
        config.addInterceptor(plugins);
        config.addMapper(OrderMapper.class);
        return new MybatisSqlSessionFactoryBuilder().build(config);
    }
}
