package io.stronger.dict;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 显式注册系统枚举并通过实例内的只读索引批量查询标签
 *
 * <p>类型：class；源文件：EnumDictProvider.java</p>
 * <p>创建时间：2026/12/30 19:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class EnumDictProvider implements DictProvider {

    private static final String PREFIX = "sys.";

    private final Map<String, Map<String, String>> index;

    private EnumDictProvider(final Map<String, Map<String, String>> index) {
        this.index = Map.copyOf(index);
    }

    public static Builder builder() {
        return new Builder();
    }

    static boolean isSystemType(final String type) {
        return type.startsWith(PREFIX);
    }

    @Override
    public Map<DictKey, String> load(final Set<DictKey> keys) {
        final var result = new HashMap<DictKey, String>();
        for (final var key : keys) {
            final var values = index.get(key.type());
            if (values == null) {
                throw new DictLoadException("系统字典类型未注册");
            }
            final var label = values.get(key.code());
            if (label != null) {
                result.put(key, label);
            }
        }
        return result;
    }

    /**
     * 在初始化时校验字典声明并为每个枚举构建独立的编码索引
     *
     * <p>类型：class；源文件：EnumDictProvider.java</p>
     * <p>创建时间：2026/12/30 19:09</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public static final class Builder {

        private final Map<String, Map<String, String>> index = new HashMap<>();

        private Builder() {
        }

        /**
         * 注册一个系统字典类型。仅在注册时读取枚举常量，查询时无需再次遍历。
         *
         * @throws IllegalArgumentException 类型、常量无效或类型、编码重复时抛出
         */
        public <E extends Enum<E> & DictEnum> Builder register(final String type, final Class<E> enumClass) {
            if (type == null || !isSystemType(type) || type.substring(PREFIX.length()).isBlank()) {
                throw new IllegalArgumentException("系统字典类型须以 sys. 开头并提供名称");
            }
            if (index.containsKey(type)) {
                throw new IllegalArgumentException("系统字典类型重复注册");
            }
            if (enumClass == null || !enumClass.isEnum() || !DictEnum.class.isAssignableFrom(enumClass)) {
                throw new IllegalArgumentException("系统字典必须是实现 DictEnum 的枚举");
            }
            final var constants = enumClass.getEnumConstants();
            if (constants.length == 0) {
                throw new IllegalArgumentException("系统字典枚举不能为空");
            }
            final var labels = new HashMap<String, String>();
            for (final var item : constants) {
                final var code = item.getCode();
                final var label = item.getLabel();
                if (code == null || code.isBlank() || label == null || label.isBlank()) {
                    throw new IllegalArgumentException("系统字典编码和标签不能为空");
                }
                if (labels.putIfAbsent(code, label) != null) {
                    throw new IllegalArgumentException("同一系统字典内的编码不能重复");
                }
            }
            index.put(type, Map.copyOf(labels));
            return this;
        }

        public EnumDictProvider build() {
            return new EnumDictProvider(index);
        }
    }
}
