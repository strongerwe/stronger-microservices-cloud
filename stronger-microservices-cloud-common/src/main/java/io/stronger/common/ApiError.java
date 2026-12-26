package io.stronger.common;

/**
 * 错误异常码配置接口（实际参考CommonApiError的枚举实现方式）
 *
 * <p>类型：interface；源文件：ApiError.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
public interface ApiError {

    /**
     * 异常代码代码
     *
     * @return {@link String }
     */
    String getCode();

    /**
     * 异常消息消息
     *
     * @return {@link String }
     */
    String getMessage();
}
