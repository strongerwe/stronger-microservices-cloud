package io.stronger.dict.config;

import io.stronger.dict.DictLoadException;
import io.stronger.dict.DictProvider;
import io.stronger.dict.DictResolver;
import io.stronger.dict.RoutingDictProvider;
import io.stronger.dict.web.DictResponseBodyAdvice;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import java.util.List;

/**
 * 为按需启用的 Servlet MVC 接口装配字典注册表、解析器和响应处理器
 *
 * <p>类型：class；源文件：DictAutoConfiguration.java</p>
 * <p>创建时间：2026/12/30 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = {"jakarta.servlet.Servlet", "org.springframework.web.servlet.DispatcherServlet"})
@ConditionalOnProperty(prefix = "stronger.dict", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(DictProperties.class)
public class DictAutoConfiguration {

    @Bean
    DictRegistry dictRegistry(final ApplicationContext context, final DictProperties properties) {
        final List<String> configured = properties.enumPackages();
        if (configured != null && !configured.isEmpty()) {
            return new DictRegistry(context, configured);
        }
        return new DictRegistry(context, AutoConfigurationPackages.has(context)
                ? AutoConfigurationPackages.get(context) : List.of());
    }

    @Bean
    @ConditionalOnMissingBean
    DictResolver strongerDictResolver(final DictRegistry registry, final ObjectProvider<DictProvider> providers) {
        final DictProvider business = providers.getIfAvailable(() -> keys -> {
            throw new DictLoadException("业务字典需要提供 DictProvider");
        });
        return new DictResolver(new RoutingDictProvider(registry.system(), business));
    }

    @Bean
    @ConditionalOnMissingBean
    DictResponseBodyAdvice dictResponseBodyAdvice(final DictRegistry registry, final DictResolver resolver,
                                                  final ObjectProvider<RequestMappingHandlerAdapter> adapters) {
        return new DictResponseBodyAdvice(registry, resolver, adapters);
    }
}
