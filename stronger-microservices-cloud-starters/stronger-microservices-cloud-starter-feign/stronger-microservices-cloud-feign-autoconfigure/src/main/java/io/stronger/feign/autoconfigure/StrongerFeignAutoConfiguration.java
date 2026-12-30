package io.stronger.feign.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 在 OpenFeign 可用时绑定配置，不向父容器注册客户端增强
 *
 * <p>类型：class；源文件：StrongerFeignAutoConfiguration.java</p>
 * <p>创建时间：2026/12/30 14:58</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@AutoConfiguration
@ConditionalOnClass(name = {"feign.Capability", "org.springframework.cloud.openfeign.FeignClientFactory"})
@EnableConfigurationProperties(StrongerFeignProperties.class)
public class StrongerFeignAutoConfiguration {

}
