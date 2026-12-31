package io.stronger.excel.spring.config;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.dict.ExcelDictIO;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.spring.StrongerExcel;
import io.stronger.excel.spring.mapping.DefaultStrongerExcel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 为批处理和 Web 应用装配注解读写服务
 *
 * <p>类型：class；源文件：ExcelAutoConfiguration.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@AutoConfiguration
@ConditionalOnClass({ExcelIO.class, ExcelDictIO.class})
@ConditionalOnProperty(prefix = "stronger.excel", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(ExcelProperties.class)
public class ExcelAutoConfiguration {

    /**
     * 应用未提供读写服务时，注册默认实现。
     *
     * @param providers 按读写操作查找业务字典提供方的入口
     * @return 当前应用上下文的 Excel 读写服务
     */
    @Bean
    @ConditionalOnMissingBean(StrongerExcel.class)
    StrongerExcel strongerExcel(final ObjectProvider<ExcelDictOptionsProvider> providers) {
        return new DefaultStrongerExcel(providers);
    }
}
