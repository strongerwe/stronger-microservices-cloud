package io.stronger.excel.spring.web;

import java.util.Iterator;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 在写入器首次探测时打开顺序数据流并管理其生命周期
 *
 * <p>类型：class；源文件：LazyRows.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class LazyRows<T> implements Iterator<T>, AutoCloseable {

    private final Supplier<Stream<T>> factory;
    private Stream<T> stream;
    private Iterator<T> iterator;

    /**
     * 保存数据流工厂，避免列映射或候选准备失败时提前打开数据源。
     *
     * @param factory 首次取数时为本次下载创建新流的工厂
     */
    LazyRows(final Supplier<Stream<T>> factory) {
        this.factory = factory;
    }

    /**
     * 首次访问时打开数据流，后续调用沿用同一迭代器。
     *
     * @return 按数据流顺序读取行对象的迭代器
     */
    private Iterator<T> rows() {
        if (iterator == null) {
            stream = Objects.requireNonNull(factory.get(), "下载流不能为空");
            iterator = stream.sequential().iterator();
        }
        return iterator;
    }

    /**
     * 检查是否还有数据，底层流可能在此时预取下一行。
     *
     * @return 仍有可读行时返回 {@code true}
     */
    @Override
    public boolean hasNext() {
        return rows().hasNext();
    }

    /**
     * 从本次下载的数据流中取出下一行。
     *
     * @return 待写入工作表的行对象
     */
    @Override
    public T next() {
        return rows().next();
    }

    /**
     * 只关闭已打开的数据流。未开始取数时不会调用工厂。
     */
    @Override
    public void close() {
        if (stream != null) {
            stream.close();
        }
    }
}
