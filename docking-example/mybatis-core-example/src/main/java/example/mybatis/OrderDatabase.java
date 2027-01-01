package example.mybatis;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.LocalCacheScope;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;

import javax.sql.DataSource;

/**
 * 创建独立订单示例使用的内存数据库与 MyBatis-Plus 插件链
 *
 * <p>类型：class；源文件：OrderDatabase.java</p>
 * <p>创建时间：2027/01/01 09:34</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
final class OrderDatabase {

    private OrderDatabase() {
    }

    /** @return 每个连接独享一份数据，关闭连接时释放内存库 */
    static DataSource dataSource() {
        final var source = new UnpooledDataSource();
        source.setDriver("org.h2.Driver");
        source.setUrl("jdbc:h2:mem:;INIT=RUNSCRIPT FROM 'classpath:orders.sql'");
        return source;
    }

    /**
     * @param scopeId 服务端确定的可见范围，绝不从请求中读取
     * @return 先限定可见范围、最后分页的插件链
     */
    static MybatisPlusInterceptor plugins(final long scopeId) {
        final var chain = new MybatisPlusInterceptor();
        chain.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override
            public Expression getTenantId() {
                return new LongValue(scopeId);
            }

            @Override
            public String getTenantIdColumn() {
                return "scope_id";
            }

            @Override
            public boolean ignoreTable(final String tableName) {
                // 明细通过关联的订单主表限制范围。
                return "demo_order_item".equalsIgnoreCase(tableName);
            }
        }));
        final var pagination = new PaginationInnerInterceptor(DbType.H2);
        pagination.setOverflow(false);
        pagination.setMaxLimit(100L);
        chain.addInnerInterceptor(pagination);
        return chain;
    }

    /**
     * @param source 示例数据源
     * @param plugins 宿主负责组装的插件链
     * @return 调用方负责关闭每次打开的会话
     */
    static SqlSessionFactory sessions(final DataSource source, final MybatisPlusInterceptor plugins) {
        final var config = new MybatisConfiguration(new Environment("orders", new JdbcTransactionFactory(), source));
        config.setLocalCacheScope(LocalCacheScope.STATEMENT);
        config.addInterceptor(plugins);
        config.addMapper(OrderMapper.class);
        return new MybatisSqlSessionFactoryBuilder().build(config);
    }
}
