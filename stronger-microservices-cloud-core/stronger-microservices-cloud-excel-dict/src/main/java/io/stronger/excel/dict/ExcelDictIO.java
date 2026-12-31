package io.stronger.excel.dict;

import io.stronger.excel.ExcelIO;
import io.stronger.excel.ExcelSchema;
import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.model.ExcelBatch;
import io.stronger.excel.model.ReadOptions;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import static io.stronger.excel.dict.exception.ExcelDictException.Reason.*;

/**
 * 在读写前一次准备当前调用的候选快照并委托 Excel Core 处理工作簿
 *
 * <p>类型：class；源文件：ExcelDictIO.java</p>
 * <p>创建时间：2026/12/31 17:44</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelDictIO {

    private final ExcelDictOptionsProvider provider;

    private ExcelDictIO(final ExcelDictOptionsProvider provider) {
        this.provider = provider;
    }

    public static ExcelDictIO local() {
        return new ExcelDictIO(null);
    }

    public static ExcelDictIO using(final ExcelDictOptionsProvider provider) {
        return new ExcelDictIO(Objects.requireNonNull(provider));
    }

    public <T> void write(final OutputStream output, final ExcelDictSchema<T> schema, final Iterator<T> rows) {
        Objects.requireNonNull(output);
        Objects.requireNonNull(rows);
        ExcelIO.write(output, prepare(schema, true), rows);
    }

    public <T> ReadReport read(final InputStream input, final ExcelDictSchema<T> schema, final ReadOptions options,
                               final BiFunction<T, Integer, ValidationError> validator,
                               final Consumer<ExcelBatch<T>> consumer) {
        Objects.requireNonNull(input);
        Objects.requireNonNull(options);
        Objects.requireNonNull(validator);
        Objects.requireNonNull(consumer);
        return ExcelIO.read(input, prepare(schema, false), options, validator, consumer);
    }

    private <T> ExcelSchema<T> prepare(final ExcelDictSchema<T> schema, final boolean writing) {
        final var types = new LinkedHashSet<String>();
        for (final var source : schema.sources()) {
            if (source.binding() == null) {
                types.add(source.type());
            }
        }
        final var options = types.isEmpty() ? Map.<String, List<DictOption>>of() : load(types);
        return schema.bind(options, writing);
    }

    private Map<String, List<DictOption>> load(final Set<String> types) {
        if (provider == null) {
            throw new ExcelDictException(MISSING_PROVIDER);
        }
        final Map<String, List<DictOption>> groups;
        try {
            groups = provider.loadOptions(Collections.unmodifiableSet(types));
        } catch (final RuntimeException failure) {
            throw new ExcelDictException(LOAD_FAILED, failure);
        }
        if (groups == null) {
            throw new ExcelDictException(INVALID_RESPONSE);
        }
        if (!types.containsAll(groups.keySet())) {
            throw new ExcelDictException(EXTRA_TYPE);
        }
        if (!groups.keySet().containsAll(types)) {
            throw new ExcelDictException(MISSING_TYPE);
        }
        return groups;
    }
}
