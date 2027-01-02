package io.stronger.mybatis.autoconfigure;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusInnerInterceptorAutoConfiguration;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.util.ClassUtils;

import javax.sql.DataSource;
import java.util.Arrays;

/**
 * 在官方插件收集前按需提供分页插件并校验单数据源接入条件
 *
 * <p>类型：class；源文件：StrongerMybatisAutoConfiguration.java</p>
 * <p>创建时间：2027/01/02 11:54</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@AutoConfiguration(after = DataSourceAutoConfiguration.class,
        before = {MybatisPlusInnerInterceptorAutoConfiguration.class, MybatisPlusAutoConfiguration.class})
@ConditionalOnClass({SqlSessionFactory.class, MybatisPlusInterceptor.class})
@ConditionalOnProperty(prefix = "stronger.mybatis", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(DataSource.class)
public class StrongerMybatisAutoConfiguration {

    private static final String PAGINATION = "com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor";
    private static final String PARSER = "net.sf.jsqlparser.statement.select.Select";
    private static final String PARSER_SUPPORT = "com.baomidou.mybatisplus.extension.parser.JsqlParserGlobal";
    private static final String PARSER_POOL = "com.baomidou.mybatisplus.jsqlparser.JsqlParserThreadPool";

    /**
     * 在所有配置注册完成后核对依赖与工厂来源，避免过早创建数据源或会话工厂。
     *
     * @return 启动阶段执行的定义检查
     */
    @Bean
    static BeanFactoryPostProcessor strongerMybatisPrerequisites() {
        return beans -> {
            final var loader = beans.getBeanClassLoader();
            if (!ClassUtils.isPresent(PAGINATION, loader) || !ClassUtils.isPresent(PARSER, loader)
                    || !ClassUtils.isPresent(PARSER_SUPPORT, loader) || !ClassUtils.isPresent(PARSER_POOL, loader)) {
                throw new IllegalStateException("分页解析器缺失，请恢复 com.baomidou:mybatis-plus-jsqlparser"
                        + " 及其传递依赖 mybatis-plus-jsqlparser-common 和 jsqlparser");
            }
            // 官方单候选条件也会接受带 @Primary 的多个数据源。
            if (beans.getBeanNamesForType(DataSource.class, true, false).length != 1) {
                throw new IllegalStateException("Stronger 分页仅支持单数据源，多数据源请设置 stronger.mybatis.enabled=false");
            }
            final var names = beans.getBeanNamesForType(SqlSessionFactory.class, true, false);
            if (names.length != 1 || !isOfficialFactory(beans, names[0])) {
                throw new IllegalStateException("需要唯一且由 MybatisPlusAutoConfiguration 创建的 SqlSessionFactory，"
                        + "当前工厂 " + Arrays.toString(names) + "，请恢复官方装配或设置 stronger.mybatis.enabled=false");
            }
        };
    }

    /** 核对工厂方法的来源，避免把同名的手工工厂当作官方工厂。 */
    private static boolean isOfficialFactory(final ConfigurableListableBeanFactory beans, final String name) {
        if (!beans.containsBeanDefinition(name)) {
            return false;
        }
        final var definition = beans.getBeanDefinition(name);
        final String owner = definition.getFactoryBeanName();
        return owner != null && "sqlSessionFactory".equals(definition.getFactoryMethodName())
                && MybatisPlusAutoConfiguration.class.equals(beans.getType(owner, false));
    }

    /**
     * 隔离可选分页类型，避免关闭组件或缺少解析器时提前加载分页类
     *
     * <p>类型：class；源文件：StrongerMybatisAutoConfiguration.java</p>
     * <p>创建时间：2027/01/02 11:54</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {PAGINATION, PARSER, PARSER_SUPPORT, PARSER_POOL})
    @EnableConfigurationProperties(StrongerMybatisProperties.class)
    static class PaginationConfiguration {

        /**
         * 仅在宿主没有声明分页或完整插件链时，提供排在范围改写插件之后的默认分页。
         *
         * @param properties 应用的分页配置
         * @return 由官方自动配置收集的分页内插件
         */
        @Bean
        @Order(Ordered.LOWEST_PRECEDENCE)
        @ConditionalOnMissingBean({MybatisPlusInterceptor.class, PaginationInnerInterceptor.class})
        PaginationInnerInterceptor strongerPaginationInnerInterceptor(final StrongerMybatisProperties properties) {
            final var pagination = new PaginationInnerInterceptor();
            pagination.setDbType(properties.pagination().dbType());
            pagination.setMaxLimit(PaginationValidator.MAX_LIMIT);
            pagination.setOverflow(false);
            return pagination;
        }

        /**
         * 让工厂自定义器先执行，再检查最终安装结果。
         *
         * @param beans 当前应用的 Bean 工厂
         * @return 在单例初始化收尾时执行的检查
         */
        @Bean
        @Lazy(false)
        SmartInitializingSingleton strongerMybatisPaginationValidator(final ConfigurableListableBeanFactory beans) {
            return () -> PaginationValidator.validate(beans);
        }
    }
}
