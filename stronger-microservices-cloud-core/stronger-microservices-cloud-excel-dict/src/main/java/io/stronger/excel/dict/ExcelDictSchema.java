package io.stronger.excel.dict;

import io.stronger.excel.ExcelSchema;
import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.model.TextGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static io.stronger.excel.dict.exception.ExcelDictException.Reason.*;

/**
 * 可跨请求复用的有序列声明，不持有任何业务候选
 *
 * <p>类型：class；源文件：ExcelDictSchema.java</p>
 * <p>创建时间：2026/12/31 17:45</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelDictSchema<T> {

    private static final int TYPE_MAX = 1_000;
    private static final int TOTAL_MAX = 10_000;

    private final String sheetName;
    private final Supplier<T> factory;
    private final List<DictSource> sources;
    private final List<BiConsumer<ExcelSchema.Builder<T>, Map<String, OptionIndex>>> columns;

    private ExcelDictSchema(final Builder<T> builder) {
        sheetName = builder.sheetName;
        factory = builder.factory;
        sources = List.copyOf(builder.sources.values());
        columns = List.copyOf(builder.columns);
    }

    public static <T> Builder<T> bean(final String sheetName, final Supplier<T> factory) {
        return new Builder<>(sheetName, factory);
    }

    List<DictSource> sources() {
        return sources;
    }

    ExcelSchema<T> bind(final Map<String, List<DictOption>> business, final boolean writing) {
        final var indexes = new HashMap<String, OptionIndex>();
        int total = 0;
        for (final var source : sources) {
            final var items = source.binding() == null ? business.get(source.type()) : source.options();
            if (items == null) {
                throw new ExcelDictException(INVALID_RESPONSE);
            }
            if (items.size() > TYPE_MAX) {
                throw new ExcelDictException(TYPE_LIMIT);
            }
            total += items.size();
            if (total > TOTAL_MAX) {
                throw new ExcelDictException(TOTAL_LIMIT);
            }
            indexes.put(source.type(), new OptionIndex(source.type(), items, writing));
        }
        return compile(indexes);
    }

    private ExcelSchema<T> compile(final Map<String, OptionIndex> indexes) {
        final var builder = ExcelSchema.bean(sheetName, factory);
        columns.forEach(column -> column.accept(builder, indexes));
        return builder.build();
    }

    /**
     * 声明普通列和绑定同一字符串属性的字典列组
     *
     * <p>类型：class；源文件：ExcelDictSchema.java</p>
     * <p>创建时间：2026/12/31 17:45</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public static final class Builder<T> {

        private final String sheetName;
        private final Supplier<T> factory;
        private final Map<String, DictSource> sources = new LinkedHashMap<>();
        private final List<BiConsumer<ExcelSchema.Builder<T>, Map<String, OptionIndex>>> columns = new ArrayList<>();

        private Builder(final String sheetName, final Supplier<T> factory) {
            this.sheetName = sheetName;
            this.factory = factory;
        }

        public Builder<T> text(final String header, final Function<T, String> getter,
                               final BiConsumer<T, String> setter) {
            columns.add((builder, indexes) -> builder.text(header, getter, setter));
            return this;
        }

        public Builder<T> integer(final String header, final Function<T, Integer> getter,
                                  final BiConsumer<T, Integer> setter) {
            columns.add((builder, indexes) -> builder.integer(header, getter, setter));
            return this;
        }

        public Builder<T> bool(final String header, final Function<T, Boolean> getter,
                               final BiConsumer<T, Boolean> setter) {
            columns.add((builder, indexes) -> builder.bool(header, getter, setter));
            return this;
        }

        /** 将完整选项写入隐藏表。仅在收件人有权取得全部候选时使用。 */
        public Builder<T> choice(final String header, final DictSource source, final Function<T, String> getter,
                                 final BiConsumer<T, String> setter) {
            checkHeader(header);
            return add(source, index -> index.choice(header), getter, setter);
        }

        public Builder<T> label(final String header, final DictSource source, final Function<T, String> getter,
                                final BiConsumer<T, String> setter) {
            checkHeader(header);
            return add(source, index -> index.label(header), getter, setter);
        }

        public Builder<T> pair(final String codeHeader, final String labelHeader, final DictSource source,
                               final Function<T, String> getter, final BiConsumer<T, String> setter) {
            checkHeader(codeHeader);
            checkHeader(labelHeader);
            return add(source, index -> index.pair(codeHeader, labelHeader), getter, setter);
        }

        private static void checkHeader(final String header) {
            if (header == null || header.isBlank()) {
                throw new IllegalArgumentException("字典列表头不能为空");
            }
        }

        private Builder<T> add(final DictSource source, final Function<OptionIndex, TextGroup> group,
                               final Function<T, String> getter, final BiConsumer<T, String> setter) {
            if (source == null || getter == null || setter == null) {
                throw new IllegalArgumentException("字典列必须声明来源和读写方法");
            }
            final var existing = sources.putIfAbsent(source.type(), source);
            if (existing != null && existing.binding() != source.binding()) {
                throw new IllegalArgumentException("同一类型不能绑定多个来源");
            }
            columns.add((builder, indexes) ->
                    builder.textGroup(group.apply(indexes.get(source.type())), getter, setter));
            return this;
        }

        public ExcelDictSchema<T> build() {
            final var schema = new ExcelDictSchema<>(this);
            // 只展开列布局，复用 Core 的表名、保留名、重复表头及物理列数校验。
            final var empty = new HashMap<String, OptionIndex>();
            sources.keySet().forEach(type -> empty.put(type, new OptionIndex(type, List.of(), false)));
            schema.compile(empty);
            return schema;
        }
    }
}
