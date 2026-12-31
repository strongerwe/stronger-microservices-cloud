package io.stronger.dict.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 将系统字典枚举绑定到唯一的 sys. 类型名
 *
 * <p>类型：@interface；源文件：SystemDict.java</p>
 * <p>创建时间：2026/12/30 20:20</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface SystemDict {

    String value();
}
