package io.stronger.excel.dict;

import io.stronger.dict.DictEnum;
import io.stronger.excel.dict.model.DictOption;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * 显式区分本地系统枚举与按操作授权的业务字典
 *
 * <p>类型：class；源文件：DictSource.java</p>
 * <p>创建时间：2026/12/31 17:44</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class DictSource {

    private final String type;
    private final Class<?> binding;
    private final List<DictOption> options;

    private DictSource(final String type, final Class<?> binding, final List<DictOption> options) {
        this.type = type;
        this.binding = binding;
        this.options = options;
    }

    public static <E extends Enum<E> & DictEnum> DictSource system(final String type, final Class<E> binding) {
        if (type == null || !type.startsWith("sys.") || type.substring(4).isBlank()
                || binding == null || !binding.isEnum() || !DictEnum.class.isAssignableFrom(binding)) {
            throw new IllegalArgumentException("系统字典需要 sys. 类型和 DictEnum 枚举");
        }
        final var codes = new HashSet<String>();
        final var options = new ArrayList<DictOption>();
        for (final E item : binding.getEnumConstants()) {
            final var option = new DictOption(item.getCode(), item.getLabel());
            if (!valid(option) || !codes.add(option.code())) {
                throw new IllegalArgumentException("系统字典候选无效或编码重复");
            }
            options.add(option);
        }
        if (options.isEmpty()) {
            throw new IllegalArgumentException("系统字典枚举不能为空");
        }
        return new DictSource(type, binding, List.copyOf(options));
    }

    public static DictSource business(final String type) {
        if (type == null || type.isBlank() || type.startsWith("sys.")) {
            throw new IllegalArgumentException("业务字典类型不能为空或使用系统前缀");
        }
        return new DictSource(type, null, List.of());
    }

    static boolean valid(final DictOption item) {
        return item != null && item.code() != null && !item.code().isBlank()
                && item.label() != null && !item.label().isBlank();
    }

    String type() {
        return type;
    }

    Class<?> binding() {
        return binding;
    }

    List<DictOption> options() {
        return options;
    }
}
