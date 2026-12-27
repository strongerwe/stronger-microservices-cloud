package io.stronger.redis.aspect;


import io.stronger.common.CommonApiError;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.common.utils.KeyParserUtils;
import io.stronger.redis.annotation.RedissonLock;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.BridgeMethodResolver;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.StandardReflectionParameterNameDiscoverer;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;


/**
 * 分布式锁AOP实现类
 *
 * <p>类型：class；源文件：RedissonLockAspect.java</p>
 * <p>创建时间：2026/12/27 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
@Aspect
public class RedissonLockAspect {

    private final RedissonClient redissonClient;

    public RedissonLockAspect(final RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Around("@annotation(redissonLock)")
    public Object around(final ProceedingJoinPoint pjp, final RedissonLock redissonLock) throws Throwable {
        if (!StringUtils.hasText(redissonLock.keyTemplate())) {
            throw new IllegalArgumentException("锁 keyTemplate 不能为空");
        }
        if (redissonLock.waitTime() < 0 ||
                (redissonLock.leaseMode() == RedissonLock.LeaseMode.FIXED && redissonLock.leaseTime() <= 0)) {
            throw new IllegalArgumentException("等待时间必须非负，固定租约必须大于 0");
        }
        String lockKey = StringUtils.hasText(redissonLock.suffix())
                ? KeyParserUtils.parse(redissonLock.keyTemplate(), resolve(redissonLock.suffix(), pjp))
                : redissonLock.keyTemplate();
        RLock lock = redissonClient.getLock(lockKey);
        boolean acquired;
        try {
            acquired = redissonLock.leaseMode() == RedissonLock.LeaseMode.WATCHDOG
                    ? lock.tryLock(redissonLock.waitTime(), redissonLock.unit())
                    : lock.tryLock(redissonLock.waitTime(), redissonLock.leaseTime(), redissonLock.unit());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // 抛出运行时异常交给事务边界处理；无事务时也不能产生二次异常。
            throw new BizRuntimeException("等待分布式锁时被中断", e);
        }
        if (!acquired) {
            throw new BizRuntimeException(CommonApiError.TRANS_LOCK_DOWN);
        }
        Throwable businessFailure = null;
        try {
            return pjp.proceed();
        } catch (Throwable e) {
            businessFailure = e;
            throw e;
        } finally {
            // 清理期间临时清除中断，避免同步 Redis 调用立即中断而无法释放；退出时恢复。
            boolean interrupted = Thread.interrupted();
            try {
                // 必须本次获取成功且仍由当前线程持有；失败/中断不释放外层重入锁。
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            } catch (Throwable releaseFailure) {
                if (businessFailure == null) {
                    throw releaseFailure;
                }
                if (businessFailure != releaseFailure) {
                    businessFailure.addSuppressed(releaseFailure);
                }
            } finally {
                if (interrupted || businessFailure instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer discoverer = new StandardReflectionParameterNameDiscoverer();

    private String resolve(final String spel, final ProceedingJoinPoint pjp) {
        Method method = getMethod(pjp);
        Object[] args = pjp.getArgs();
        // 创建 SpEL 上下文
        StandardEvaluationContext context = new StandardEvaluationContext();
        // 尝试获取真实参数名
        String[] paramNames = discoverer.getParameterNames(method);
        if (paramNames != null) {
            for (int i = 0; i < paramNames.length; i++) {
                context.setVariable(paramNames[i], args[i]);
            }
        }
        // 索引变量兜底（#arg0/#p0/#a0）
        for (int i = 0; i < args.length; i++) {
            context.setVariable("arg" + i, args[i]);
            context.setVariable("a" + i, args[i]);
            context.setVariable("p" + i, args[i]);
        }
        // 解析 SpEL
        Expression expression = parser.parseExpression(spel);
        return expression.getValue(context, String.class);
    }

    private static Method getMethod(final ProceedingJoinPoint pjp) {
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        Method method = AopUtils.getMostSpecificMethod(signature.getMethod(), pjp.getTarget().getClass());
        return BridgeMethodResolver.findBridgedMethod(method);
    }
}
