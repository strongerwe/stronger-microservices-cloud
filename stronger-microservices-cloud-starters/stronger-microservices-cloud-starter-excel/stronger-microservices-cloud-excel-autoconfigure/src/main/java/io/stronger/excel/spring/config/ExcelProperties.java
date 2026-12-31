package io.stronger.excel.spring.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 绑定 Excel 读写及 Servlet 下载开关
 *
 * <p>类型：record；源文件：ExcelProperties.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@ConfigurationProperties("stronger.excel")
public record ExcelProperties(@DefaultValue("true") boolean enabled, @DefaultValue Web web) {

    /**
     * 绑定 Servlet MVC 下载开关
     *
     * <p>类型：record；源文件：ExcelProperties.java</p>
     * <p>创建时间：2026/12/31 22:18</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public record Web(@DefaultValue("true") boolean enabled) {
    }
}
