package io.stronger.log.aspect;

import io.stronger.common.exception.BizException;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.domain.system.SysOperLog;
import io.stronger.log.annotation.AopLog;
import io.stronger.log.enums.BusinessStatus;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * @author wuq
 * @version 1.0.0
 * @class LogAspect.java
 * @department Software Product Division
 * @company 91360 med tech
 * @date 2026/12/26 22:43
 * @desc 操作日志记录处理
 */
@Aspect
public class LogAspect {
    public static final int DEFAULT_MAX_LENGTH = 3096;
    private static final Logger log = LoggerFactory.getLogger(LogAspect.class);
    private static final int MAX_URL_LENGTH = 255;
    private static final int MAX_CONTENT_LENGTH = 2000;
    private final int maxLength;

    public LogAspect() {
        this(DEFAULT_MAX_LENGTH);
    }

    public LogAspect(int maxLength) {
        this.maxLength = Math.max(0, maxLength);
    }

    @Around("@annotation(aopLog)")
    public Object around(ProceedingJoinPoint joinPoint, AopLog aopLog) throws Throwable {
        String prefix = logPrefix(joinPoint, aopLog.title());
        LogDataSerializer serializer = new LogDataSerializer(aopLog.excludeParamNames());
        SysOperLog operLog = beginOperation(joinPoint, aopLog, prefix, serializer);

        long start = System.nanoTime();
        Object result = null;
        Throwable failure = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            operLog.setCostTime(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
            operLog.setCreateTime(Instant.now());
            try {
                if (failure == null) {
                    operLog.setStatus(BusinessStatus.SUCCESS.ordinal());
                    if (aopLog.isSaveResponseData()) {
                        String json = serializer.toJson(result);
                        operLog.setJsonResult(truncate(json, MAX_CONTENT_LENGTH));
                        log.info("{}响应结果[{}ms]:{}", prefix, operLog.getCostTime(), fileMessage(json));
                    }
                } else {
                    operLog.setStatus(BusinessStatus.FAIL.ordinal());
                    operLog.setErrorMsg(truncate(failure.getMessage(), MAX_CONTENT_LENGTH));
                    logFailure(prefix, failure, operLog, aopLog.isSaveResponseData(), serializer);
                }
                saveOperLog(operLog);
            } catch (Exception ex) {
                // 日志处理失败不能影响业务返回值或覆盖原始异常。
                log.warn("{}记录操作日志失败", prefix, ex);
            }
        }
    }

    private String logPrefix(JoinPoint joinPoint, String title) {
        String traceId = MDC.get("traceId");
        if (!StringUtils.hasText(traceId)) {
            traceId = UUID.randomUUID().toString().replace("-", "");
        }
        String type = joinPoint.getTarget().getClass().getSimpleName();
        return type + "." + joinPoint.getSignature().getName() + "|" + title + "[" + traceId + "]";
    }

    private SysOperLog beginOperation(JoinPoint joinPoint, AopLog aopLog, String prefix, LogDataSerializer serializer) {
        SysOperLog operLog = new SysOperLog();
        operLog.setTitle(aopLog.title());
        operLog.setBusinessType(aopLog.businessType().ordinal());
        operLog.setOperatorType(0); // 当前注解未区分操作人类别，默认为其它
        operLog.setMethod(joinPoint.getTarget().getClass().getName() + "." + joinPoint.getSignature().getName() + "()");
        operLog.setOperTime(Instant.now());
        try {
            HttpServletRequest request = captureRequest(joinPoint, operLog);
            if (aopLog.isSaveRequestData()) {
                String params = serializer.requestParams(joinPoint, request);
                operLog.setOperParam(truncate(params, MAX_CONTENT_LENGTH));
                log.info("{}请求入参:{}", prefix, fileMessage(params));
            }
        } catch (Exception ex) {
            log.warn("{}记录请求入参失败", prefix, ex);
        }
        return operLog;
    }

    private HttpServletRequest captureRequest(JoinPoint joinPoint, SysOperLog operLog) {
        HttpServletRequest request = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? attrs.getRequest() : null;
        if (request == null) {
            for (Object arg : joinPoint.getArgs()) {
                if (arg instanceof HttpServletRequest httpRequest) {
                    request = httpRequest;
                    break;
                }
            }
        }
        if (request != null) {
            operLog.setRequestMethod(request.getMethod());
            operLog.setOperUrl(truncate(request.getRequestURI(), MAX_URL_LENGTH));
            operLog.setOperIp(request.getRemoteAddr());
            var principal = request.getUserPrincipal();
            operLog.setOperName(principal != null ? principal.getName() : request.getRemoteUser());
        }
        return request;
    }

    private void logFailure(String prefix, Throwable failure, SysOperLog operLog, boolean showData,
                            LogDataSerializer serializer) {
        Object response = switch (failure) {
            case BizRuntimeException ex -> ex.wrapperResponse();
            case BizException ex -> ex.wrapperResponse();
            default -> null;
        };
        if (response != null) {
            log.warn("{}自定义业务异常[{}ms]:{}", prefix, operLog.getCostTime(),
                    showData ? fileMessage(serializer.toJson(response)) : failure.getClass().getSimpleName());
        } else {
            String message = showData && failure.getMessage() != null
                    ? fileMessage(failure.getMessage().replace('\r', ' ').replace('\n', ' '))
                    : failure.getClass().getSimpleName();
            log.error("{}出现异常[{}ms]:{}", prefix, operLog.getCostTime(), message);
        }
    }

    private String fileMessage(String value) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return truncate(value, maxLength) + "...(truncated, total=" + value.length() + ")";
    }

    private String truncate(String value, int limit) {
        return value == null || value.length() <= limit ? value : value.substring(0, limit);
    }

    protected void saveOperLog(SysOperLog operLog) {
        // TODO 远程调用操作日志服务，持久化 operLog。
    }
}
