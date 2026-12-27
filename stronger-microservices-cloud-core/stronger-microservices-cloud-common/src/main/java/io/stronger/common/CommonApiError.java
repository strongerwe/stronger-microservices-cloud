package io.stronger.common;


/**
 * 基础错误异常码
 *
 * <p>类型：class；源文件：CommonApiError.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
public enum CommonApiError implements ApiError {
    /**
     * 成功
     */
    SUCCESS("0", "SUCCESS"),
    /**
     * 拒绝访问
     */
    ACCESS_DENIED("401", "ACCESS_DENIED"),
    /**
     * 无效参数
     */
    INVALID_ARGUMENT("400", "请求参数错误(参考字段：{0})"),
    /**
     * 服务内部错误
     */
    INTERNAL_ERROR("-1", "服务内部错误"),
    /**
     * 内部异常
     */
    INTERNAL_EXCEPTION("500", "服务内部异常"),
    /**
     * 转锁
     */
    TRANS_LOCK_DOWN("500", "当前提交正在处理中, 请勿频繁操作!"),
    ;

    CommonApiError(String code, String message) {
        this.code = code;
        this.message = message;
    }

    private final String code;
    private final String message;

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }
}
