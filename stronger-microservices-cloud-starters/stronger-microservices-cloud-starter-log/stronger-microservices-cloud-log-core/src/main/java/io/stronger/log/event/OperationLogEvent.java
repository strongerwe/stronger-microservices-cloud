package io.stronger.log.event;

import io.stronger.log.enums.BusinessStatus;
import io.stronger.log.enums.BusinessType;

import java.time.Instant;

/**
 * 一次同步方法调用的只读操作记录，正文已经过过滤和截断
 *
 * <p>类型：record；源文件：OperationLogEvent.java</p>
 * <p>创建时间：2026/12/30 09:52</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public record OperationLogEvent(
        String traceId,
        String title,
        BusinessType businessType,
        String method,
        String requestMethod,
        String requestUrl,
        String clientIp,
        String operator,
        Instant startedAt,
        Instant finishedAt,
        long durationMillis,
        BusinessStatus status,
        String requestData,
        String responseData,
        String exceptionType,
        String businessCode) {
}
