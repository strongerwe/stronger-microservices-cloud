package io.stronger.feign;

/**
 * 将已分类的失败转换为客户端约定的异常
 *
 * <p>类型：interface；源文件：RemoteFailureMapper.java</p>
 * <p>创建时间：2026/12/30 14:57</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@FunctionalInterface
public interface RemoteFailureMapper {

    /**
     * 转换异常
     *
     * @param failure 失败
     * @return {@link RuntimeException }
     */
    RuntimeException map(final RemoteCallException failure);
}
