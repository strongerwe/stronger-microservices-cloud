package io.stronger.excel.spring.mapping;

import io.stronger.excel.dict.ExcelDictIO;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;
import io.stronger.excel.spring.StrongerExcel;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.ObjectProvider;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 按应用复用模型声明，按读写操作选择业务字典提供方
 *
 * <p>类型：class；源文件：DefaultStrongerExcel.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class DefaultStrongerExcel implements StrongerExcel, DisposableBean {

    private final ConcurrentHashMap<Class<?>, ExcelMapping<?>> mappings = new ConcurrentHashMap<>();
    private final ObjectProvider<ExcelDictOptionsProvider> providers;

    /**
     * 创建当前应用上下文的读写服务。
     *
     * @param providers 业务字典提供方的延迟查找入口，仅在模型包含业务字典列时使用
     */
    public DefaultStrongerExcel(final ObjectProvider<ExcelDictOptionsProvider> providers) {
        this.providers = providers;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <T> ReadReport read(final InputStream input, final Class<T> model, final ReadOptions options,
                               final BiFunction<T, Integer, ValidationError> validator,
                               final Consumer<ExcelBatch<T>> consumer) {
        final var mapping = mapping(model);
        return engine(mapping).read(input, mapping.schema(), options, validator, consumer);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <T> void write(final OutputStream output, final Class<T> model, final Iterator<T> rows) {
        final var mapping = mapping(model);
        engine(mapping).write(output, mapping.schema(), rows);
    }

    /**
     * 首次使用模型时编译列定义，后续按同一个类对象复用，不缓存业务候选。
     *
     * @param model 本次读写使用的模型类
     * @param <T>   模型对应的行类型
     * @return 与模型类型匹配的列映射
     */
    @SuppressWarnings("unchecked")
    private <T> ExcelMapping<T> mapping(final Class<T> model) {
        return (ExcelMapping<T>) mappings.computeIfAbsent(model, ExcelMapping::compile);
    }

    /**
     * 为本次读写选择字典来源。普通列和纯枚举列无需查询 Spring 容器。
     *
     * @param mapping 已编译的列映射，用于判断是否需要业务字典
     * @return 本次读写使用的字典引擎，缺少提供方时由引擎在准备业务候选时报告错误
     * @throws IllegalStateException 存在多个业务字典提供方且无法唯一选定
     */
    private ExcelDictIO engine(final ExcelMapping<?> mapping) {
        if (!mapping.business()) {
            return ExcelDictIO.local();
        }
        try {
            final var provider = providers.getIfAvailable();
            return provider == null ? ExcelDictIO.local() : ExcelDictIO.using(provider);
        } catch (final NoUniqueBeanDefinitionException failure) {
            throw new IllegalStateException("请为 ExcelDictOptionsProvider 指定 @Primary", failure);
        }
    }

    /**
     * 应用上下文关闭时释放缓存的模型类和列映射。
     */
    @Override
    public void destroy() {
        mappings.clear();
    }
}
