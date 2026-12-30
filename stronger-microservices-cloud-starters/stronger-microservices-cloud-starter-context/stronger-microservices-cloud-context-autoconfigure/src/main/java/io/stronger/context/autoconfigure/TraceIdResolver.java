package io.stronger.context.autoconfigure;

/**
 * 进一步筛选或映射来自可信入口的单个合规跟踪号
 *
 * <p>类型：interface；源文件：TraceIdResolver.java</p>
 * <p>创建时间：2026/12/30 12:15</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@FunctionalInterface
public interface TraceIdResolver {

    /**
     * 返回 null 表示放弃此候选，改为生成新标识。
     */
    String resolve(final String candidate);
}
