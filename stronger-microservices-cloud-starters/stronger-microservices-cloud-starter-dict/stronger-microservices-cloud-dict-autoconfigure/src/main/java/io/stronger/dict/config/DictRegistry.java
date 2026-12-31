package io.stronger.dict.config;

import io.stronger.dict.DictEnum;
import io.stronger.dict.EnumDictProvider;
import io.stronger.dict.annotation.SystemDict;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按应用上下文保存系统枚举类型映射和只读查询索引
 *
 * <p>类型：class；源文件：DictRegistry.java</p>
 * <p>创建时间：2026/12/30 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class DictRegistry {

    private final Map<Class<?>, String> types;
    private final EnumDictProvider system;

    DictRegistry(final ApplicationContext context, final List<String> packages) {
        final var scanner = new ClassPathScanningCandidateComponentProvider(false, context.getEnvironment()) {
            @Override
            protected boolean isCandidateComponent(final AnnotatedBeanDefinition definition) {
                // 非法声明也交给注册器诊断，不以普通 Spring Bean 的可实例化条件过滤。
                return true;
            }
        };
        scanner.setResourceLoader(context);
        scanner.addIncludeFilter(new AnnotationTypeFilter(SystemDict.class, false));
        final var builder = EnumDictProvider.builder();
        final var names = new HashMap<Class<?>, String>();
        for (final String base : packages) {
            if (base == null || base.isBlank() || base.contains("*")) {
                throw new IllegalArgumentException("stronger.dict.enum-packages 须指定应用包名");
            }
            for (final var candidate : scanner.findCandidateComponents(base)) {
                final Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), context.getClassLoader());
                if (!names.containsKey(type)) {
                    final String name = type.getDeclaredAnnotation(SystemDict.class).value();
                    register(builder, name, type);
                    names.put(type, name);
                }
            }
        }
        types = Map.copyOf(names);
        system = builder.build();
    }

    // 反射得到的 Class 无法静态表达 Enum<E> & DictEnum，交由 Core 统一校验。
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void register(final EnumDictProvider.Builder builder, final String name, final Class<?> type) {
        try {
            builder.register(name, (Class) type);
        } catch (final IllegalArgumentException cause) {
            throw new IllegalArgumentException("系统字典注册失败 " + type.getName() + " (" + name + ")", cause);
        }
    }

    public String typeOf(final Class<? extends DictEnum> type) {
        final String name = types.get(type);
        if (name == null) {
            throw new IllegalArgumentException("未注册系统字典 " + type.getName());
        }
        return name;
    }

    public EnumDictProvider system() {
        return system;
    }
}
