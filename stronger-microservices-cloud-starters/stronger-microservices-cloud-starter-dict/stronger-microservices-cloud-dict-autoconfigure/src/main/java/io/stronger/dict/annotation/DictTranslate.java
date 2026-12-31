package io.stronger.dict.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 为控制器方法启用整批字典解析
 *
 * <p>类型：@interface；源文件：DictTranslate.java</p>
 * <p>创建时间：2026/12/30 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DictTranslate {

    DictOutput output() default DictOutput.PROPERTY;
}
