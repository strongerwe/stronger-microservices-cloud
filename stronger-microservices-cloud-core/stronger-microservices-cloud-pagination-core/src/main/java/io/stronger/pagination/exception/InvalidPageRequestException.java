package io.stronger.pagination.exception;

import java.io.Serial;

/**
 * 标识分页请求中的非法字段，不携带业务查询内容
 *
 * <p>类型：class；源文件：InvalidPageRequestException.java</p>
 * <p>创建时间：2027/01/01 00:35</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public final class InvalidPageRequestException extends IllegalArgumentException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String field;

    /**
     * @param field 请求字段名称
     * @param reason 违反的分页规则
     */
    public InvalidPageRequestException(final String field, final String reason) {
        super(field + " " + reason);
        this.field = field;
    }

    /**
     * @return 需要调用方修正的字段名
     */
    public String field() {
        return field;
    }
}
