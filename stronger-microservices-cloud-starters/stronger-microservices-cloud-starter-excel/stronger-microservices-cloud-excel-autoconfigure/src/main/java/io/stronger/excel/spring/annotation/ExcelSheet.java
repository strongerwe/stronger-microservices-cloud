package io.stronger.excel.spring.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 指定唯一业务工作表名称
 *
 * <p>类型：@interface；源文件：ExcelSheet.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ExcelSheet {
    /**
     * 指定导入和导出共用的业务工作表名称。
     *
     * @return 非空工作表名，包含下拉列时不得使用保留名 {@code _stronger_options}
     */
    String value();
}
