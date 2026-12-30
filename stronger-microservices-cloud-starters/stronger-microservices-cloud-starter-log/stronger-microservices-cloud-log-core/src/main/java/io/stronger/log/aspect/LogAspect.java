package io.stronger.log.aspect;

import io.stronger.common.exception.BizException;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.log.annotation.AopLog;
import io.stronger.log.enums.BusinessStatus;
import io.stronger.log.event.OperationLogEvent;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 操作日志记录处理
 *
 * <p>类型：class；源文件：LogAspect.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 1.0.0
 * @since 2026-12-18
 */
@Aspect
public class LogAspect {
    public static final int DEFAULT_MAX_LENGTH = 3096;
    private static final Logger log = LoggerFactory.getLogger(LogAspect.class);
    private static final int MAX_URL_LENGTH = 255;
    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final Pattern BUSINESS_CODE = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private final int maxLength;

    public LogAspect() {
        this(DEFAULT_MAX_LENGTH);
    }

    public LogAspect(final int maxLength) {
        this.maxLength = Math.max(0, maxLength);
    }

    @Around("@annotation(aopLog)")
    public Object around(final ProceedingJoinPoint joinPoint, final AopLog aopLog) throws Throwable {
        final String current = MDC.get("traceId");
        final String traceId = StringUtils.hasText(current) ? current : UUID.randomUUID().toString().replace("-", "");
        final Class<?> target = joinPoint.getTarget().getClass();
        final String method = joinPoint.getSignature().getName();
        final String prefix = target.getSimpleName() + "." + method + "|" + aopLog.title() + "[" + traceId + "]";
        final RequestSnapshot request = capture(joinPoint, aopLog, traceId, prefix);

        final Instant startedAt = Instant.now();
        final long start = System.nanoTime();
        Object result = null;
        Throwable failure = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            final long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            final Instant finishedAt = Instant.now();
            try {
                final boolean show = aopLog.isSaveResponseData();
                final String code = show ? businessCode(failure) : null;
                final String type = failure == null ? null : failure.getClass().getName();
                String response = null;
                if (failure instanceof BizRuntimeException || failure instanceof BizException) {
                    final String summary = code == null ? type : type + " {\"code\":\"" + code + "\"}";
                    log.warn("{}自定义业务异常[{}ms]:{}", prefix, duration, summary);
                } else if (failure != null) {
                    log.error("{}出现异常[{}ms]:{}", prefix, duration, type);
                } else if (show && request.serializer() != null) {
                    response = request.serializer().toJson(result);
                    log.info("{}响应结果[{}ms]:{}", prefix, duration, fileMessage(response));
                }
                saveOperLog(new OperationLogEvent(traceId, aopLog.title(), aopLog.businessType(),
                        target.getName() + "." + method + "()", request.method(), request.url(), request.ip(),
                        request.operator(), startedAt, finishedAt, duration,
                        failure == null ? BusinessStatus.SUCCESS : BusinessStatus.FAIL,
                        request.data(), truncate(response, MAX_CONTENT_LENGTH), type, code));
            } catch (Exception ex) {
                log.warn("{}记录操作日志失败，异常类型={}", prefix, ex.getClass().getName());
            }
        }
    }

    private RequestSnapshot capture(final ProceedingJoinPoint point, final AopLog annotation,
                                    final String traceId, final String prefix) {
        try {
            final var signature = (MethodSignature) point.getSignature();
            final var method = AopUtils.getMostSpecificMethod(signature.getMethod(), point.getTarget().getClass());
            final Object[] args = point.getArgs();
            final var serializer = new LogDataSerializer(method, args, annotation.excludeParamNames(), traceId);
            final HttpServletRequest request = currentRequest(args);
            String data = null;
            if (annotation.isSaveRequestData()) {
                data = serializer.requestParams(args, request);
                log.info("{}请求入参:{}", prefix, fileMessage(data));
            }
            data = truncate(data, MAX_CONTENT_LENGTH);
            if (request == null) {
                return new RequestSnapshot(serializer, null, null, null, null, data);
            }
            final var principal = request.getUserPrincipal();
            final String url = serializer.requestUrl(request, annotation.isSaveRequestData());
            return new RequestSnapshot(serializer, request.getMethod(), truncate(url, MAX_URL_LENGTH),
                    request.getRemoteAddr(), principal == null ? request.getRemoteUser() : principal.getName(), data);
        } catch (Exception ex) {
            log.warn("{}采集请求失败，异常类型={}", prefix, ex.getClass().getName());
            return new RequestSnapshot(null, null, null, null, null, null);
        }
    }

    private static HttpServletRequest currentRequest(final Object[] args) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        for (final Object arg : args) {
            if (arg instanceof HttpServletRequest request) {
                return request;
            }
        }
        return null;
    }

    private static String businessCode(final Throwable failure) {
        final String code = switch (failure) {
            case BizRuntimeException ex -> ex.getCode();
            case BizException ex -> ex.getCode();
            case null, default -> null;
        };
        return code != null && BUSINESS_CODE.matcher(code).matches() ? code : null;
    }

    private String fileMessage(final String value) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return truncate(value, maxLength) + "...(truncated, total=" + value.length() + ")";
    }

    private static String truncate(final String value, final int limit) {
        return value == null || value.length() <= limit ? value : value.substring(0, limit);
    }

    protected void saveOperLog(final OperationLogEvent event) {
        // TODO 远程调用操作日志服务，持久化操作日志。
    }

    /**
     * 保存调用前的请求快照及本次响应使用的过滤规则
     *
     * <p>类型：record；源文件：LogAspect.java</p>
     * <p>创建时间：2026/12/30 09:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private record RequestSnapshot(LogDataSerializer serializer, String method, String url,
                                   String ip, String operator, String data) {
    }
}
