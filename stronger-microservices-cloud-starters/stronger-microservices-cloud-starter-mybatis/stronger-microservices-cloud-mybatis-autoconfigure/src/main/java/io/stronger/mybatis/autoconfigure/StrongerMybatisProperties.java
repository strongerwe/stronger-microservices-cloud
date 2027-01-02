package io.stronger.mybatis.autoconfigure;

import com.baomidou.mybatisplus.annotation.DbType;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 控制 MyBatis 分页自动装配及默认插件方言
 *
 * <p>类型：record；源文件：StrongerMybatisProperties.java</p>
 * <p>创建时间：2027/01/02 11:54</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@ConfigurationProperties("stronger.mybatis")
public record StrongerMybatisProperties(
        /** 是否启用 Stronger 默认分页与启动校验。 */
        @DefaultValue("true") boolean enabled,
        /** 框架创建分页插件时使用的配置。 */
        @DefaultValue Pagination pagination) {

    /**
     * 设置默认分页插件的数据库类型
     *
     * <p>类型：record；源文件：StrongerMybatisProperties.java</p>
     * <p>创建时间：2027/01/02 11:54</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    public record Pagination(
            /** 省略时由 MyBatis-Plus 在执行分页时识别方言。 */
            DbType dbType) {
    }
}
