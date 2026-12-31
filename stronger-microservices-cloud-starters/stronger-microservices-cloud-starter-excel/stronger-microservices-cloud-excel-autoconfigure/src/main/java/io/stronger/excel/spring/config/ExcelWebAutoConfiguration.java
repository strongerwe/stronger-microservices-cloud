package io.stronger.excel.spring.config;

import io.stronger.excel.spring.StrongerExcel;
import io.stronger.excel.spring.web.DefaultExcelDownloads;
import io.stronger.excel.spring.web.ExcelDownloads;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 仅为具备读写服务的 Servlet MVC 应用装配附件下载
 *
 * <p>类型：class；源文件：ExcelWebAutoConfiguration.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@AutoConfiguration(after = ExcelAutoConfiguration.class)
@ConditionalOnClass(name = {"jakarta.servlet.http.HttpServletResponse", "org.springframework.web.servlet.DispatcherServlet"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "stronger.excel", name = {"enabled", "web.enabled"},
        havingValue = "true", matchIfMissing = true)
@ConditionalOnSingleCandidate(StrongerExcel.class)
public class ExcelWebAutoConfiguration {

    /**
     * 为启用下载功能的 Servlet MVC 应用注册默认下载服务。
     *
     * @param excel 容器唯一选定的读写服务，可以是应用自定义实现
     * @return 负责暂存并发送 XLSX 附件的下载服务
     */
    @Bean
    @ConditionalOnMissingBean(ExcelDownloads.class)
    ExcelDownloads excelDownloads(final StrongerExcel excel) {
        return new DefaultExcelDownloads(excel);
    }
}
