package io.stronger.excel.spring.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 按正整数序号排列参与导入导出的属性
 *
 * <p>类型：@interface；源文件：ExcelColumn.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface ExcelColumn {
    /**
     * 指定导出时写入、导入时核对的表头。双列模式下此名称用于编码列。
     *
     * @return 展开后在工作表内唯一的非空表头
     */
    String value();

    /**
     * 指定字段的相对顺序。序号可以不连续，导出时按升序紧凑排列。
     *
     * @return 同一模型内唯一的正整数序号
     */
    int order();
}
