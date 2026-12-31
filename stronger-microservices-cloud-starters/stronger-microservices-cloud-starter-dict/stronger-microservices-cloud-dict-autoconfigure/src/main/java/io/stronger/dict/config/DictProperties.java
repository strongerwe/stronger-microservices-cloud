package io.stronger.dict.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * 配置字典组件开关和系统枚举的扫描范围
 *
 * <p>类型：record；源文件：DictProperties.java</p>
 * <p>创建时间：2026/12/30 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 * @param enabled 是否启用 Servlet MVC 字典解析
 * @param enumPackages 系统字典枚举所在的包，未配置时使用应用启动包
 */
@ConfigurationProperties("stronger.dict")
public record DictProperties(
        @DefaultValue("true") boolean enabled,
        List<String> enumPackages) {
}
