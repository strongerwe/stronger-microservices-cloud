package io.stronger.log.annotation;


import io.stronger.log.enums.BusinessType;

import java.lang.annotation.*;

/**
 * 在 Spring Bean 方法上记录操作日志，入参和响应通过同一 traceId 关联。
 * 默认写入应用日志，可通过 logging.file.name 指定文件，通过 stronger.log.max-length 限制单次输出长度。
 *
 * <p>类型：@interface；源文件：AopLog.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
@Target({ElementType.PARAMETER, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AopLog {

    /**
     * 模块
     */
    String title() default "";

    /**
     * 功能
     */
    BusinessType businessType() default BusinessType.OTHER;

    /**
     * 是否记录过滤后的请求参数。请求头和 Cookie 绑定的参数始终跳过。
     */
    boolean isSaveRequestData() default true;

    /**
     * 是否记录过滤后的响应正文，关闭时同时隐藏业务异常码。
     */
    boolean isSaveResponseData() default true;

    /**
     * 除默认密码字段外，还需排除的请求参数名和响应字段名
     */
    String[] excludeParamNames() default {};
}
