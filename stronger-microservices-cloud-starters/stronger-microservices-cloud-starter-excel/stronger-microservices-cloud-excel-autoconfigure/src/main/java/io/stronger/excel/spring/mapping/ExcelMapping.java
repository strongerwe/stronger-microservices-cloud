package io.stronger.excel.spring.mapping;

import io.stronger.dict.DictEnum;
import io.stronger.excel.dict.DictSource;
import io.stronger.excel.dict.ExcelDictSchema;
import io.stronger.excel.spring.annotation.ExcelColumn;
import io.stronger.excel.spring.annotation.ExcelDict;
import io.stronger.excel.spring.annotation.ExcelDictMode;
import io.stronger.excel.spring.annotation.ExcelSheet;
import io.stronger.excel.spring.exception.ExcelMappingException;

import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeMap;

/**
 * 将直接声明的 JavaBean 属性编译为可复用的列定义
 *
 * <p>类型：record；源文件：ExcelMapping.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
record ExcelMapping<T>(ExcelDictSchema<T> schema, boolean business) {

    /**
     * 按列序号编译当前类直接声明的字段，校验双列展开后的表头及属性读写方法。
     *
     * @param model 标注工作表名称且具有公开无参构造方法的 JavaBean 类
     * @param <T>   每行数据对应的类型
     * @return 可复用的列定义及是否需要业务字典的标记
     * @throws ExcelMappingException 模型、列声明或字典来源不符合映射要求
     */
    static <T> ExcelMapping<T> compile(final Class<T> model) {
        final var sheet = model.getDeclaredAnnotation(ExcelSheet.class);
        if (sheet == null || sheet.value().isBlank()) {
            throw new ExcelMappingException(model, null, "需要有效的 @ExcelSheet 表名");
        }
        final var constructor = constructor(model);
        final var columns = new TreeMap<Integer, Field>();
        final var headers = new HashSet<String>();
        for (final var field : model.getDeclaredFields()) {
            final var column = field.getAnnotation(ExcelColumn.class);
            if (column == null) {
                if (field.isAnnotationPresent(ExcelDict.class)) {
                    throw invalid(field, "@ExcelDict 必须同时标注 @ExcelColumn");
                }
                continue;
            }
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers())) {
                throw invalid(field, "需要可写的实例字段");
            }
            if (column.order() < 1 || columns.putIfAbsent(column.order(), field) != null) {
                throw invalid(field, "order 必须是唯一正整数");
            }
            final var dict = field.getAnnotation(ExcelDict.class);
            if (column.value().isBlank() || !headers.add(column.value())
                    || (dict != null && dict.mode() == ExcelDictMode.PAIR && !headers.add(dict.labelHeader()))) {
                throw invalid(field, "物理表头不能为空或重复");
            }
        }
        if (columns.isEmpty()) {
            throw new ExcelMappingException(model, null, "至少需要一列");
        }
        final var properties = properties(model);
        final var builder = ExcelDictSchema.bean(sheet.value(), () -> create(constructor));
        final var sources = new HashMap<String, DictSource>();
        final var bindings = new HashMap<String, Class<? extends DictEnum>>();
        for (final var field : columns.values()) {
            final var property = properties.get(field.getName());
            if (property == null || property.getReadMethod() == null || property.getWriteMethod() == null
                    || property.getReadMethod().getReturnType() != field.getType()
                    || property.getWriteMethod().getParameterTypes()[0] != field.getType()) {
                throw invalid(field, "需要与字段类型一致的公开 getter 和 setter");
            }
            try {
                bind(builder, field, property, sources, bindings);
            } catch (final ExcelMappingException failure) {
                throw failure;
            } catch (final RuntimeException failure) {
                throw invalid(field, "请检查字典类型、枚举或表头声明");
            }
        }
        try {
            return new ExcelMapping<>(builder.build(), bindings.containsValue(DictEnum.class));
        } catch (final IllegalArgumentException failure) {
            throw new ExcelMappingException(model, null, "请检查表名、保留名和展开后的列数及表头");
        }
    }

    /**
     * 将一个属性绑定到普通列或字典列。双列模式会在编码列后追加名称列。
     *
     * @param builder  按物理列顺序接收映射的构建器
     * @param field    声明表头和可选字典规则的字段
     * @param property 已校验读写方法和类型的属性描述
     * @param sources  当前模型中按字典类型复用的来源
     * @param bindings 各字典类型已绑定的枚举类，业务类型以 {@link DictEnum} 标记
     * @param <T>      每行数据对应的类型
     */
    private static <T> void bind(final ExcelDictSchema.Builder<T> builder, final Field field,
                                 final PropertyDescriptor property, final Map<String, DictSource> sources,
                                 final Map<String, Class<? extends DictEnum>> bindings) {
        final String header = field.getAnnotation(ExcelColumn.class).value();
        final Method read = property.getReadMethod();
        final Method write = property.getWriteMethod();
        final var dict = field.getAnnotation(ExcelDict.class);
        if (dict != null) {
            if (field.getType() != String.class) {
                throw invalid(field, "字典原码必须为 String");
            }
            if (dict.mode() == ExcelDictMode.PAIR ? dict.labelHeader().isBlank() : !dict.labelHeader().isEmpty()) {
                throw invalid(field, "仅 PAIR 需要非空 labelHeader");
            }
            final var previous = bindings.putIfAbsent(dict.type(), dict.enumClass());
            if (previous != null && previous != dict.enumClass()) {
                throw invalid(field, "同一字典类型不能绑定多个来源");
            }
            final var source = sources.computeIfAbsent(dict.type(), key -> source(dict, field));
            switch (dict.mode()) {
                case CHOICE -> builder.choice(header, source, v -> (String) invoke(read, v),
                        (v, s) -> invoke(write, v, s));
                case LABEL -> builder.label(header, source, v -> (String) invoke(read, v),
                        (v, s) -> invoke(write, v, s));
                case PAIR -> builder.pair(header, dict.labelHeader(), source, v -> (String) invoke(read, v),
                        (v, s) -> invoke(write, v, s));
            }
        } else if (field.getType() == String.class) {
            builder.text(header, v -> (String) invoke(read, v), (v, s) -> invoke(write, v, s));
        } else if (field.getType() == Integer.class) {
            builder.integer(header, v -> (Integer) invoke(read, v), (v, n) -> invoke(write, v, n));
        } else if (field.getType() == Boolean.class) {
            builder.bool(header, v -> (Boolean) invoke(read, v), (v, b) -> invoke(write, v, b));
        } else {
            throw invalid(field, "普通列仅支持 String、Integer 和 Boolean");
        }
    }

    /**
     * 根据字典类型前缀校验枚举声明并创建来源。
     *
     * @param dict  字段上的字典声明，{@code sys.} 类型必须指定枚举，业务类型须省略枚举
     * @param field 声明字典的字段，用于定位配置错误
     * @return 本地系统枚举来源或按操作加载的业务字典来源
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static DictSource source(final ExcelDict dict, final Field field) {
        if (dict.type().startsWith("sys.")) {
            if (!dict.enumClass().isEnum() || !DictEnum.class.isAssignableFrom(dict.enumClass())) {
                throw invalid(field, "系统来源需要实现 DictEnum 的枚举");
            }
            // 注解的 Class 属性不能声明 Enum 与 DictEnum 的交叉上界。
            return DictSource.system(dict.type(), (Class) dict.enumClass());
        }
        if (dict.enumClass() != DictEnum.class) {
            throw invalid(field, "业务来源不能指定枚举");
        }
        return DictSource.business(dict.type());
    }

    /**
     * 在读取文件前检查模型能否通过公开无参构造方法实例化。
     *
     * @param model 待检查的模型类
     * @param <T>   待创建的行类型
     * @return 导入时用于创建行对象的构造方法
     * @throws ExcelMappingException 模型不可实例化或缺少可访问的公开无参构造方法
     */
    private static <T> Constructor<T> constructor(final Class<T> model) {
        if (!Modifier.isPublic(model.getModifiers()) || Modifier.isAbstract(model.getModifiers())
                || model.isRecord() || model.isEnum()) {
            throw new ExcelMappingException(model, null, "需要可实例化的公开 JavaBean");
        }
        try {
            final var constructor = model.getConstructor();
            if (constructor.canAccess(null)) {
                return constructor;
            }
        } catch (final NoSuchMethodException ignored) {
            // 与不可访问的构造方法使用相同诊断。
        }
        throw new ExcelMappingException(model, null, "需要公开无参构造方法");
    }

    /**
     * 按 JavaBean 属性名建立索引，供列绑定时匹配字段的读写方法。
     *
     * @param model 待解析的模型类
     * @return 属性名到属性描述的映射
     */
    private static Map<String, PropertyDescriptor> properties(final Class<?> model) {
        try {
            final var bean = Introspector.getBeanInfo(model, Object.class, Introspector.IGNORE_ALL_BEANINFO);
            final var properties = new HashMap<String, PropertyDescriptor>();
            for (final var property : bean.getPropertyDescriptors()) {
                properties.put(property.getName(), property);
            }
            return properties;
        } catch (final IntrospectionException failure) {
            throw new ExcelMappingException(model, null, "无法解析 JavaBean 属性");
        }
    }

    /**
     * 构造可定位到具体模型字段的声明异常。
     *
     * @param field  声明不合法的字段
     * @param reason 违反的映射约束，不包含业务数据
     * @return 带模型类名和字段名的异常
     */
    private static ExcelMappingException invalid(final Field field, final String reason) {
        return new ExcelMappingException(field.getDeclaringClass(), field.getName(), reason);
    }

    /**
     * 为当前导入行创建独立对象。
     *
     * @param constructor 编译映射时已校验的无参构造方法
     * @param <T>         行对象类型
     * @return 等待填充列值的行对象
     */
    private static <T> T create(final Constructor<T> constructor) {
        try {
            return constructor.newInstance();
        } catch (final ReflectiveOperationException failure) {
            throw accessFailure(failure);
        }
    }

    /**
     * 调用行对象的属性访问方法，导出时取值，导入时赋值。
     *
     * @param method    编译映射时绑定的 getter 或 setter
     * @param target    当前行对象
     * @param arguments 调用 getter 时留空，调用 setter 时传入转换后的列值
     * @return 属性访问方法的返回值，方法返回 {@code void} 时为 {@code null}
     */
    private static Object invoke(final Method method, final Object target, final Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (final ReflectiveOperationException failure) {
            throw accessFailure(failure);
        }
    }

    /**
     * 解开反射调用的异常包装，保留模型构造方法或访问方法抛出的原始异常。
     *
     * @param failure 构造行对象或访问属性时捕获的反射异常
     * @return 原始运行时异常，或保留首因的状态异常
     */
    private static RuntimeException accessFailure(final ReflectiveOperationException failure) {
        final var cause = failure instanceof InvocationTargetException ? failure.getCause() : failure;
        return cause instanceof RuntimeException runtime ? runtime : new IllegalStateException("模型访问失败", cause);
    }
}
