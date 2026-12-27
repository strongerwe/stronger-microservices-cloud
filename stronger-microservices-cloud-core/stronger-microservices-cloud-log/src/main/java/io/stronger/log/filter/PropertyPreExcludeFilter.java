package io.stronger.log.filter;

import com.alibaba.fastjson2.filter.SimplePropertyPreFilter;

/**
 * 配置排出字段过滤器
 *
 * <p>类型：enum；源文件：PropertyPreExcludeFilter.java</p>
 * <p>创建时间：2026-12-18 10:43:06</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026-12-18
 */
public class PropertyPreExcludeFilter extends SimplePropertyPreFilter {

    public PropertyPreExcludeFilter() {
    }

    /**
     * 添加排除
     *
     * @param filters 过滤器
     * @return {@link PropertyPreExcludeFilter }
     */
    public PropertyPreExcludeFilter addExcludes(String... filters) {
        for (String filter : filters) {
            this.getExcludes().add(filter);
        }
        return this;
    }
}
