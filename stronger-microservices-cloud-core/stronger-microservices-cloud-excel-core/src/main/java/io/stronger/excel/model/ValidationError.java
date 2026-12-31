package io.stronger.excel.model;

import java.util.Objects;

/**
 * 业务校验器返回的首个列错误，提示由业务方脱敏
 *
 * <p>类型：record；源文件：ValidationError.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record ValidationError(String column, String code, String message) {

    public ValidationError {
        if (column == null || column.isBlank() || code == null || code.isBlank()) {
            throw new IllegalArgumentException("错误列名和错误码不能为空");
        }
        Objects.requireNonNull(message, "message");
        if (message.codePointCount(0, message.length()) > 256) {
            message = message.substring(0, message.offsetByCodePoints(0, 256));
        }
    }
}
