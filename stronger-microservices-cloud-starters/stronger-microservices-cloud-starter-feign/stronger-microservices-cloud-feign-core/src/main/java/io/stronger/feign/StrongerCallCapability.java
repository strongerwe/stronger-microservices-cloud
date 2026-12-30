package io.stronger.feign;

import feign.Capability;
import feign.InvocationHandlerFactory;
import feign.InvocationHandlerFactory.MethodHandler;
import feign.ResponseInterceptor;
import feign.Types;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 在同步远程方法边界关联响应状态、转换失败并记录单次摘要
 *
 * <p>类型：class；源文件：StrongerCallCapability.java</p>
 * <p>创建时间：2026/12/30 14:57</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class StrongerCallCapability implements Capability {
    private static final Logger LOG = LoggerFactory.getLogger(StrongerCallCapability.class);
    private static final Pattern SAFE_CODE = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private final ScopedValue<Call> current = ScopedValue.newInstance();
    private final String client;
    private final boolean summaryEnabled;
    private final RemoteFailureMapper mapper;

    public StrongerCallCapability(final String client, final boolean summaryEnabled, final RemoteFailureMapper mapper) {
        this.client = Objects.requireNonNull(client);
        this.summaryEnabled = summaryEnabled;
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public InvocationHandlerFactory enrich(final InvocationHandlerFactory delegate) {
        return (target, dispatch) -> {
            final Map<Method, MethodHandler> handlers = new LinkedHashMap<>(dispatch);
            // 保留默认方法原有的代理绑定。它调用的每个远程方法自行计数。
            handlers.replaceAll((method, handler) -> method.isDefault() || method.getDeclaringClass() == Object.class
                    ? handler : args -> invoke(method.getName(), handler, args));
            return delegate.create(target, handlers);
        };
    }

    @Override
    public ResponseInterceptor.Chain enrich(final ResponseInterceptor.Chain delegate) {
        return context -> {
            if (current.isBound()) {
                final Call call = current.get();
                call.status = context.response().status();
                call.returnType = Types.getRawType(context.returnType());
            }
            return delegate.next(context);
        };
    }

    private Object invoke(final String method, final MethodHandler handler, final Object[] args) throws Throwable {
        final Call call = new Call();
        final long start = System.nanoTime();
        try {
            final Object result;
            try {
                result = ScopedValue.where(current, call).call(() -> handler.invoke(args));
            } catch (final Throwable error) {
                final RemoteCallException failure = RemoteFailures.classify(call.status, error);
                if (failure == null) {
                    throw RemoteFailures.original(error);
                }
                throw call.map(failure);
            }
            final RemoteCallException failure = RemoteFailures.checkResult(call.status, call.returnType, result);
            if (failure != null) {
                throw call.map(failure);
            }
            call.outcome = "OK";
            return result;
        } finally {
            if (summaryEnabled && LOG.isInfoEnabled()) {
                final long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                LOG.info("client={} method={} status={} outcome={} elapsedMs={}{}", client, method,
                        call.status == null ? "-" : call.status, call.outcome, elapsed, call.codeSuffix);
            }
        }
    }

    /**
     * 保存一次调用独有的摘要数据，避免异常或嵌套分派串用状态
     *
     * <p>类型：class；源文件：StrongerCallCapability.java</p>
     * <p>创建时间：2026/12/30 14:57</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    private final class Call {
        private Integer status;
        private Class<?> returnType;
        private String outcome = "ERROR";
        private String codeSuffix = "";

        private RuntimeException map(final RemoteCallException failure) {
            outcome = failure.getKind().name();
            final String code = failure.getBusinessCode();
            if (code != null && SAFE_CODE.matcher(code).matches()) {
                codeSuffix = " businessCode=" + code;
            }
            return Objects.requireNonNull(mapper.map(failure), "RemoteFailureMapper returned null");
        }
    }
}
