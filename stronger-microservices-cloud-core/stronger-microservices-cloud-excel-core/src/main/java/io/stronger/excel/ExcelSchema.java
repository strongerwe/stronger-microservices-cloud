package io.stronger.excel;

import io.stronger.excel.model.TextGroup;
import io.stronger.excel.model.ValidationError;
import org.apache.poi.ss.util.WorkbookUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 有序的单工作表列定义，供导入和导出共用
 *
 * <p>类型：class；源文件：ExcelSchema.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelSchema<T> {

    private final String sheetName;
    private final Supplier<T> factory;
    private final List<Column<T, ?>> columns;
    private final List<Integer> groups;

    private ExcelSchema(final Builder<T> builder) {
        sheetName = builder.sheetName;
        factory = builder.factory;
        columns = List.copyOf(builder.columns);
        groups = List.copyOf(builder.groups);
    }

    public static <T> Builder<T> bean(final String sheetName, final Supplier<T> factory) {
        return new Builder<>(sheetName, factory);
    }

    public String sheetName() {
        return sheetName;
    }

    T newRow() {
        return Objects.requireNonNull(factory.get(), "行对象不能为空");
    }

    List<Column<T, ?>> columns() {
        return columns;
    }

    boolean hasDropdown() {
        return groups.stream().anyMatch(i -> columns.get(i).group().dropdown() != null);
    }

    // 原始单元格全部通过后才按顺序转换。整行成功后再赋值，避免部分调用 setter。
    ValidationError convert(final Object[] values) {
        for (final int i : groups) {
            final var group = columns.get(i).group();
            final String first = (String) values[i];
            final var texts = group.headers().size() == 1 ? Collections.singletonList(first)
                    : Collections.unmodifiableList(Arrays.asList(first, (String) values[i + 1]));
            final var result = group.decode().apply(texts);
            if (result.error() != null) {
                if (!group.headers().contains(result.error().column())) {
                    throw new IllegalArgumentException("转换错误必须指向组内列");
                }
                return result.error();
            }
            values[i] = result.value();
        }
        return null;
    }

    int columnNumber(final String name) {
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).name().equals(name)) {
                return i + 1;
            }
        }
        throw new IllegalArgumentException("校验器指定了未声明的列");
    }

    /**
     * 保存列名和读写同一类型值的访问方法
     *
     * <p>类型：record；源文件：ExcelSchema.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    record Column<T, V>(String name, Class<V> type, Function<T, V> getter,
                        BiConsumer<T, V> setter, TextGroup group) {
        void assign(final T target, final Object value) {
            setter.accept(target, type.cast(value));
        }
    }

    /**
     * 按应用声明的顺序构建列映射
     *
     * <p>类型：class；源文件：ExcelSchema.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public static final class Builder<T> {

        private final String sheetName;
        private final Supplier<T> factory;
        private final List<Column<T, ?>> columns = new ArrayList<>();
        private final Set<String> names = new HashSet<>();
        private final List<Integer> groups = new ArrayList<>();

        private Builder(final String sheetName, final Supplier<T> factory) {
            WorkbookUtil.validateSheetName(sheetName);
            if (sheetName.isBlank()) {
                throw new IllegalArgumentException("工作表名不能为空白");
            }
            this.sheetName = sheetName;
            this.factory = Objects.requireNonNull(factory, "factory");
        }

        public Builder<T> text(final String name, final Function<T, String> getter,
                               final BiConsumer<T, String> setter) {
            return add(name, String.class, getter, setter);
        }

        public Builder<T> integer(final String name, final Function<T, Integer> getter,
                                  final BiConsumer<T, Integer> setter) {
            return add(name, Integer.class, getter, setter);
        }

        public Builder<T> bool(final String name, final Function<T, Boolean> getter,
                               final BiConsumer<T, Boolean> setter) {
            return add(name, Boolean.class, getter, setter);
        }

        public Builder<T> textGroup(final TextGroup group, final Function<T, String> getter,
                                    final BiConsumer<T, String> setter) {
            final var headers = group.headers();
            if (group.dropdown() != null && WorkbookLayout.OPTIONS.equalsIgnoreCase(sheetName)) {
                throw new IllegalArgumentException("下拉模板不能使用辅助表名作为业务表名");
            }
            headers.forEach(this::checkName);
            if (headers.size() == 2 && headers.getFirst().equals(headers.getLast())) {
                throw new IllegalArgumentException("列组内不能有重复表头");
            }
            final var first = new Column<>(headers.getFirst(), String.class,
                    Objects.requireNonNull(getter), Objects.requireNonNull(setter), group);
            groups.add(columns.size());
            names.add(first.name());
            columns.add(first);
            if (headers.size() == 2) {
                // 第二列仅参与物理坐标和类型检查，组内读写由首列统一处理。
                text(headers.getLast(), row -> null, (row, value) -> { });
            }
            return this;
        }

        private <V> Builder<T> add(final String name, final Class<V> type,
                                   final Function<T, V> getter, final BiConsumer<T, V> setter) {
            checkName(name);
            columns.add(new Column<>(name, type, Objects.requireNonNull(getter), Objects.requireNonNull(setter), null));
            names.add(name);
            return this;
        }

        private void checkName(final String name) {
            if (name == null || name.isBlank() || names.contains(name)) {
                throw new IllegalArgumentException("列名不能为空或重复");
            }
        }

        public ExcelSchema<T> build() {
            if (columns.isEmpty() || columns.size() > 16_384) {
                throw new IllegalArgumentException("XLSX 列数必须在 1 至 16384 之间");
            }
            return new ExcelSchema<>(this);
        }
    }
}
