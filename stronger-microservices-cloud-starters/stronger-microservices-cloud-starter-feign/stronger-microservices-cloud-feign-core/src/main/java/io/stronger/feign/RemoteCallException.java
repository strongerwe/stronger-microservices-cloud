package io.stronger.feign;

import java.io.Serial;

/**
 * 表示已识别的远程调用失败，消息中仅包含分类
 *
 * <p>类型：class；源文件：RemoteCallException.java</p>
 * <p>创建时间：2026/12/30 14:57</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class RemoteCallException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 区分业务、协议及传输阶段的失败
     *
     * <p>类型：enum；源文件：RemoteCallException.java</p>
     * <p>创建时间：2026/12/30 14:57</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public enum Kind {
        BUSINESS, HTTP, EMPTY, DECODE, TIMEOUT, TRANSPORT
    }

    private final Kind kind;
    private final Integer status;
    private final String businessCode;

    RemoteCallException(final Kind kind, final Integer status, final String businessCode, final Throwable cause) {
        super("Remote call failed: " + kind, cause);
        this.kind = kind;
        this.status = status;
        this.businessCode = businessCode;
    }

    public Kind getKind() {
        return kind;
    }

    /**
     * 未收到响应时为 null。
     */
    public Integer getStatus() {
        return status;
    }

    /**
     * 业务拒绝时的原始业务码。展示前由应用校验并映射。
     */
    public String getBusinessCode() {
        return businessCode;
    }
}
