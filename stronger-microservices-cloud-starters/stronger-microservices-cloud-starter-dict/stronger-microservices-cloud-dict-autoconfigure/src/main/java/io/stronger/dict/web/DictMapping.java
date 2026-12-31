package io.stronger.dict.web;

import io.stronger.dict.DictKey;
import io.stronger.dict.annotation.BizDict;
import io.stronger.dict.annotation.EnumDict;
import io.stronger.dict.config.DictRegistry;
import org.springframework.beans.BeanUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * 保存单个编码属性的读取方式、字典类型和可选的标签写入方法
 *
 * <p>类型：record；源文件：DictMapping.java</p>
 * <p>创建时间：2026/12/30 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
record DictMapping(String name, String type, String target, Method reader, Method writer) {

    static List<DictMapping> inspect(final Class<?> vo, final DictRegistry registry, final boolean append) {
        final var mappings = new ArrayList<DictMapping>();
        final var sources = new HashSet<String>();
        final var targets = new HashSet<String>();
        ReflectionUtils.doWithFields(vo, field -> {
            final var system = field.getAnnotation(EnumDict.class);
            final var business = field.getAnnotation(BizDict.class);
            if (system == null && business == null) {
                return;
            }
            final String name = field.getName();
            try {
                if (system != null && business != null || !sources.add(name)) {
                    throw new IllegalArgumentException("编码属性只能有一个字典来源");
                }
                if (business != null && (business.value().isBlank() || business.value().startsWith("sys."))) {
                    throw new IllegalArgumentException("业务类型不能为空或使用 sys. 前缀");
                }
                final String type = system != null ? registry.typeOf(system.value()) : business.value();
                final String target = system != null ? system.target() : business.target();
                final String property = target.isEmpty() ? name + "Label" : target;
                if (property.isBlank() || (!append && !targets.add(property))) {
                    throw new IllegalArgumentException("标签目标空白或重复");
                }
                final Method reader = accessor(vo, name, false);
                final Method writer = append ? null : accessor(vo, property, true);
                mappings.add(new DictMapping(name, type, target, reader, writer));
            } catch (final IllegalArgumentException cause) {
                throw new IllegalArgumentException(vo.getName() + "." + name + " 字典映射错误", cause);
            }
        });
        for (final String target : targets) {
            if (sources.contains(target)) {
                throw new IllegalArgumentException(vo.getName() + "." + target + " 不能覆盖编码属性");
            }
        }
        return List.copyOf(mappings);
    }

    private static Method accessor(final Class<?> vo, final String name, final boolean write) {
        final var descriptor = BeanUtils.getPropertyDescriptor(vo, name);
        if (descriptor != null && descriptor.getPropertyType() == String.class) {
            final Method method = write ? descriptor.getWriteMethod() : descriptor.getReadMethod();
            if (method != null) {
                ReflectionUtils.makeAccessible(method);
                return method;
            }
        }
        throw new IllegalArgumentException(name + (write ? " 必须是可写字符串属性" : " 必须是可读字符串属性"));
    }

    DictKey read(final Object row) {
        return new DictKey(type, (String) ReflectionUtils.invokeMethod(reader, row));
    }

    void write(final Object row, final String label) {
        ReflectionUtils.invokeMethod(writer, row, label);
    }
}
