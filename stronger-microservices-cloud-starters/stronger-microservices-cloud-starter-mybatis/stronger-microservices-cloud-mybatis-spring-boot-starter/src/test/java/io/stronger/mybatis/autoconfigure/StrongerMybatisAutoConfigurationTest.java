package io.stronger.mybatis.autoconfigure;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusInnerInterceptorAutoConfiguration;
import com.baomidou.mybatisplus.autoconfigure.SqlSessionFactoryBeanCustomizer;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.annotation.Order;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证官方 MyBatis-Plus 插件收集、条件退让、失败诊断和实际工厂校验
 *
 * <p>类型：class；源文件：StrongerMybatisAutoConfigurationTest.java</p>
 * <p>创建时间：2027/01/02 11:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class StrongerMybatisAutoConfigurationTest {

    private static final String OFF = "stronger.mybatis.enabled=false";
    private static final String DIALECT = "stronger.mybatis.pagination.db-type=";
    private final ApplicationContextRunner empty = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(StrongerMybatisAutoConfiguration.class,
                    MybatisPlusInnerInterceptorAutoConfiguration.class, MybatisPlusAutoConfiguration.class));
    // 不提供 JDBC 地址。若初始化分页插件时探测连接，默认启动就会失败。
    private final ApplicationContextRunner runner = empty.withBean("source", DataSource.class, UnpooledDataSource::new);

    @Test
    void noDataSourceDoesNotActivatePagination() {
        empty.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(DataSource.class)
                .doesNotHaveBean(PaginationInnerInterceptor.class).doesNotHaveBean(SqlSessionFactory.class)
                .doesNotHaveBean("strongerMybatisPaginationValidator"));
    }

    @Test
    void installsExactlyOneDefaultWithoutOpeningAConnection() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(MybatisPlusInterceptor.class)
                    .hasSingleBean(PaginationInnerInterceptor.class).hasBean("strongerPaginationInnerInterceptor");
            final var page = context.getBean(PaginationInnerInterceptor.class);
            assertThat(page.getDbType()).isNull();
            assertThat(page.getMaxLimit()).isEqualTo(100L);
            assertThat(page.isOverflow()).isFalse();
            assertThat(installed(context.getBean(SqlSessionFactory.class))).containsExactly(page);
        });
        runner.withPropertyValues(DIALECT + "h2").run(context ->
                assertThat(context.getBean(PaginationInnerInterceptor.class).getDbType()).isEqualTo(DbType.H2));
    }

    @Test
    void disabledSkipsBindingAndKeepsHostChain() {
        final var disabled = runner.withPropertyValues(OFF, DIALECT + "invalid");
        disabled.run(context -> assertThat(context).hasNotFailed().hasSingleBean(SqlSessionFactory.class)
                .doesNotHaveBean(StrongerMybatisProperties.class).doesNotHaveBean(PaginationInnerInterceptor.class)
                .doesNotHaveBean("strongerMybatisPaginationValidator"));
        final var host = chain(new Scope());
        disabled.withBean(MybatisPlusInterceptor.class, () -> host).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(MybatisPlusInterceptor.class);
            assertThat(context.getBean(MybatisPlusInterceptor.class)).isSameAs(host);
            assertThat(installed(context.getBean(SqlSessionFactory.class))).containsExactlyElementsOf(host.getInterceptors());
        });
    }

    @Test
    void retainsScopeAndUsesHostPaginationOrWholeChain() {
        final var scope = new Scope();
        final var page = page();
        final var scoped = runner.withBean(Scope.class, () -> scope).withPropertyValues(DIALECT + "mysql");
        scoped.run(context -> {
            final var defaultPage = context.getBean(PaginationInnerInterceptor.class);
            assertThat(defaultPage.getDbType()).isEqualTo(DbType.MYSQL);
            assertThat(installed(context.getBean(SqlSessionFactory.class))).containsExactly(scope, defaultPage);
        });
        scoped.withBean(PaginationInnerInterceptor.class, () -> page).run(context -> {
            assertThat(context).doesNotHaveBean("strongerPaginationInnerInterceptor");
            assertThat(installed(context.getBean(SqlSessionFactory.class))).containsExactly(scope, page);
            assertThat(page.getDbType()).isEqualTo(DbType.H2);
        });
        final var host = chain(scope, page);
        scoped.withBean(MybatisPlusInterceptor.class, () -> host).run(context -> {
            assertThat(context).doesNotHaveBean(PaginationInnerInterceptor.class);
            assertThat(context.getBean(MybatisPlusInterceptor.class)).isSameAs(host);
            assertThat(installed(context.getBean(SqlSessionFactory.class))).containsExactly(scope, page);
            assertThat(page.getDbType()).isEqualTo(DbType.H2);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void multipleSourcesAreRejectedEvenWithPrimary(final boolean primary) {
        final var multiple = runner.withBean("other", DataSource.class, UnpooledDataSource::new,
                definition -> definition.setPrimary(primary));
        rejects(multiple, "单数据源");
        multiple.withPropertyValues(OFF).run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"sqlSessionFactory", "manualFactory"})
    void handwrittenFactoryCannotPassByName(final String name) {
        final var source = new UnpooledDataSource();
        final var environment = new Environment("manual", new JdbcTransactionFactory(), source);
        final var manual = empty.withBean(DataSource.class, () -> source).withBean(name, SqlSessionFactory.class,
                () -> new SqlSessionFactoryBuilder().build(new Configuration(environment)));
        rejects(manual, "MybatisPlusAutoConfiguration");
        manual.withPropertyValues(OFF).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void multipleFactoriesAreRejectedBeforeSelectingOne() {
        final var manual = runner.withBean("first", SqlSessionFactory.class,
                        () -> new SqlSessionFactoryBuilder().build(new Configuration()))
                .withBean("second", SqlSessionFactory.class,
                        () -> new SqlSessionFactoryBuilder().build(new Configuration()));
        rejects(manual, "唯一");
    }

    @Test
    void missingFactoryIsExplicit() {
        final var noFactory = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(StrongerMybatisAutoConfiguration.class))
                .withBean(DataSource.class, UnpooledDataSource::new);
        rejects(noFactory, "SqlSessionFactory");
        noFactory.withPropertyValues(OFF).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void invalidDialectNamesItsProperty() {
        rejects(runner.withPropertyValues(DIALECT + "invalid"), "stronger.mybatis.pagination.db-type");
    }

    @ParameterizedTest
    @ValueSource(strings = {"com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor",
            "net.sf.jsqlparser", "com.baomidou.mybatisplus.extension.parser.JsqlParserGlobal",
            "com.baomidou.mybatisplus.jsqlparser.JsqlParserThreadPool"})
    void parserExclusionIsSafeOnlyWhenDisabled(final String missing) {
        final var limited = runner.withClassLoader(new FilteredClassLoader(missing));
        rejects(limited, "mybatis-plus-jsqlparser");
        limited.withPropertyValues(OFF).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void inspectsFactoryAfterCustomizationInsteadOfCountingSpringBeans() {
        rejects(runner.withBean(SqlSessionFactoryBeanCustomizer.class,
                () -> factory -> factory.setPlugins(new Interceptor[0])), "MybatisPlusInterceptor，实际为 0");
        rejects(runner.withBean(SqlSessionFactoryBeanCustomizer.class,
                () -> factory -> factory.setPlugins(chain(page()), chain(page()))), "MybatisPlusInterceptor，实际为 2");
        rejects(runner.withBean("scope", Scope.class, Scope::new)
                .withBean(MybatisPlusInterceptor.class, () -> chain(page())), "未装入内插件 scope");
    }

    @Test
    void invalidChainsAreRejectedAndCorrectedChainStarts() {
        rejectsChain("PaginationInnerInterceptor，实际为 0", new Scope());
        rejectsChain("PaginationInnerInterceptor，实际为 2", page(), page());
        rejectsChain("末尾", page(), new Scope());
        for (final Long limit : new Long[]{null, 99L, 101L}) {
            final var bad = page();
            bad.setMaxLimit(limit);
            rejectsChain("maxLimit=100", bad);
        }
        final var overflow = page();
        overflow.setOverflow(true);
        rejectsChain("overflow=false", overflow);
        runner.withBean(MybatisPlusInterceptor.class, () -> chain(new Scope(), page()))
                .run(context -> assertThat(context).hasNotFailed());
    }

    private void rejectsChain(final String message, final InnerInterceptor... plugins) {
        rejects(runner.withBean(MybatisPlusInterceptor.class, () -> chain(plugins)), message);
    }

    private static void rejects(final ApplicationContextRunner application, final String message) {
        application.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining(message);
        });
    }

    private static List<InnerInterceptor> installed(final SqlSessionFactory factory) {
        final var plugins = factory.getConfiguration().getInterceptors();
        assertThat(plugins).hasSize(1);
        return ((MybatisPlusInterceptor) plugins.getFirst()).getInterceptors();
    }

    private static PaginationInnerInterceptor page() {
        final var page = new PaginationInnerInterceptor(DbType.H2);
        page.setMaxLimit(100L);
        return page;
    }

    private static MybatisPlusInterceptor chain(final InnerInterceptor... plugins) {
        final var chain = new MybatisPlusInterceptor();
        chain.setInterceptors(List.of(plugins));
        return chain;
    }

    /**
     * 模拟明确声明执行顺序的宿主范围插件
     *
     * <p>类型：class；源文件：StrongerMybatisAutoConfigurationTest.java</p>
     * <p>创建时间：2027/01/02 11:58</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @Order(10)
    static final class Scope implements InnerInterceptor {
    }
}
