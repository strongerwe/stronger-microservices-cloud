package io.stronger.feign;

import feign.FeignException;
import feign.codec.DecodeException;
import io.stronger.common.CommonApiError;
import io.stronger.common.WrapperResponse;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.feign.RemoteCallException.Kind;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * 依据响应声明和异常类型识别同步调用失败
 *
 * <p>类型：class；源文件：RemoteFailures.java</p>
 * <p>创建时间：2026/12/30 14:57</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
final class RemoteFailures {
    private RemoteFailures() {
    }

    static RemoteCallException checkResult(final Integer status, final Class<?> type, final Object result) {
        // 保留宿主对 dismiss404 等非成功响应的显式处理。
        if (status == null || status < 200 || status >= 300 || type == void.class || type == Void.class) {
            return null;
        }
        if (result == null) {
            return new RemoteCallException(Kind.EMPTY, status, null, null);
        }
        if (type != WrapperResponse.class) {
            return null;
        }
        if (!(result instanceof WrapperResponse<?> response) || response.code() == null || response.code().isBlank()) {
            return new RemoteCallException(Kind.DECODE, status, null, null);
        }
        return CommonApiError.SUCCESS.getCode().equals(response.code()) ? null
                : new RemoteCallException(Kind.BUSINESS, status, response.code(), null);
    }

    static Throwable original(final Throwable error) {
        if (error instanceof DecodeException && error.getCause() instanceof BizRuntimeException business) {
            return business;
        }
        return error;
    }

    static RemoteCallException classify(final Integer status, final Throwable error) {
        if (original(error) != error || !(error instanceof FeignException || error instanceof IOException)) {
            return null;
        }
        final Kind kind;
        if (status != null && (status < 200 || status >= 300)) {
            kind = Kind.HTTP;
        } else if (isTimeout(error)) {
            kind = Kind.TIMEOUT;
        } else if (error instanceof DecodeException) {
            kind = Kind.DECODE;
        } else if (error instanceof IOException || error.getCause() instanceof IOException) {
            kind = Kind.TRANSPORT;
        } else {
            return null;
        }
        return new RemoteCallException(kind, status, null, error);
    }

    private static boolean isTimeout(final Throwable error) {
        Throwable cause = error;
        for (int depth = 0; cause != null && depth < 32; depth++) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException
                    || cause instanceof TimeoutException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }
}
