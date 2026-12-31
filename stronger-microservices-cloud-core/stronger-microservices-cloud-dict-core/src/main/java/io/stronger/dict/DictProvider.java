package io.stronger.dict;

import java.util.Map;
import java.util.Set;

/**
 * 批量加载当前数据范围内的字典标签
 *
 * <p>类型：interface；源文件：DictProvider.java</p>
 * <p>创建时间：2026/12/30 19:07</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@FunctionalInterface
public interface DictProvider {

    /**
     * 同步查询所有请求键。提供方须在合并分组前确认查询完整且同键标签无冲突。
     *
     * @param keys 非空、只读的去重键集，可包含多种类型
     * @return 仅包含命中项的映射，未命中可省略键，全部未命中返回空映射
     * @throws DictLoadException 查询不完整或同一键存在冲突标签时抛出，禁止返回部分结果
     */
    Map<DictKey, String> load(final Set<DictKey> keys);
}
