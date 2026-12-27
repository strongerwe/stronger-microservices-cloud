package io.stronger.common.exception;


import io.stronger.common.CommonApiError;
import io.stronger.common.WrapperResponse;

/**
 * 业务异常（声明式异常）
 *
 * <p>类型：class；源文件：BizException.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
public class BizException extends Throwable {

    /**
     * 响应状态码
     */
    private final String code;

    public String getCode() {
        return code;
    }

    public BizException(String message) {
        super(message);
        this.code = CommonApiError.INTERNAL_EXCEPTION.getCode();
    }

    public BizException(Throwable e) {
        super(e.getMessage(), e);
        this.code = CommonApiError.INTERNAL_EXCEPTION.getCode();
    }


    public BizException(CommonApiError apiError) {
        super(apiError.getMessage());
        this.code = apiError.getCode();
    }

    public BizException(String code, String message) {
        super(message);
        this.code = code;
    }

    public BizException(String message, Throwable cause) {
        super(message, cause);
        this.code = CommonApiError.INTERNAL_EXCEPTION.getCode();
    }

    public WrapperResponse<?> wrapperResponse() {
        return WrapperResponse.exception(this);
    }
}
