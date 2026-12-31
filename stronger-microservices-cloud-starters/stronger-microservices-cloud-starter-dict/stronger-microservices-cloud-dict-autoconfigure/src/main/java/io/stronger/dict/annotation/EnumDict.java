package io.stronger.dict.annotation;

import io.stronger.dict.DictEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 指定响应编码对应的系统字典枚举及标签目标
 *
 * <p>类型：@interface；源文件：EnumDict.java</p>
 * <p>创建时间：2026/12/30 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface EnumDict {

    Class<? extends DictEnum> value();

    String target() default "";
}
