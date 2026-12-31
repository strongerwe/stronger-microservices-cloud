package io.stronger.excel.spring.annotation;

import io.stronger.dict.DictEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 指定字符串原码的字典来源和表格展示方式
 *
 * <p>类型：@interface；源文件：ExcelDict.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ExcelDict {
    /**
     * 指定字典来源。同一类型的列在一次读写中共享候选。
     *
     * @return 以 {@code sys.} 开头的系统字典类型或业务字典类型
     */
    String type();

    /**
     * 指定导出展示和导入反查方式。下拉模式会将全部候选写入工作簿。
     *
     * @return 显式选择的下拉、标签或编码与名称双列模式
     */
    ExcelDictMode mode();

    /**
     * 为系统字典指定实现 {@link DictEnum} 的枚举类，业务字典省略此项。
     *
     * @return 本地枚举类，未指定时返回 {@code DictEnum.class}
     */
    Class<? extends DictEnum> enumClass() default DictEnum.class;

    /**
     * 指定紧随编码列的名称列表头。导入时以编码列为准。
     *
     * @return {@link ExcelDictMode#PAIR} 模式下必填的非空表头，其他模式留空
     */
    String labelHeader() default "";
}
