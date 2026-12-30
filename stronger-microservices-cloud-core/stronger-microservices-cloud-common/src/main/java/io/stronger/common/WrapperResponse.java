package io.stronger.common;

import io.stronger.common.exception.BizException;
import io.stronger.common.exception.BizRuntimeException;

/**
 * 定义应用接口的响应结构并关联请求追踪标识。
 *
 * <p>类型：record；源文件：ApiResponse.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
public record WrapperResponse<T>(String code, String message, T data) {

    /**
     * 成功
     *
     * @param data 数据
     * @return {@link WrapperResponse }<{@link T }>
     */
    public static <T> WrapperResponse<T> success(final T data) {
        return new WrapperResponse<>(CommonApiError.SUCCESS.getCode(), CommonApiError.SUCCESS.getMessage(), data);
    }

    /**
     * 失败
     *
     * @param error 错误
     * @return {@link WrapperResponse }<{@link Void }>
     */
    public static WrapperResponse<Void> failure(ApiError error) {
        return new WrapperResponse<>(error.getCode(), error.getMessage(), null);
    }

    /**
     * 异常
     *
     * @param e e
     * @return {@link WrapperResponse }<{@link ? }>
     */
    public static WrapperResponse<?> exception(BizException e) {
        return new WrapperResponse<>(e.getCode(), e.getMessage(), null);
    }

    /**
     * 异常
     *
     * @param e e
     * @return {@link WrapperResponse }<{@link ? }>
     */
    public static WrapperResponse<?> exception(BizRuntimeException e) {
        return new WrapperResponse<>(e.getCode(), e.getMessage(), null);
    }
}
