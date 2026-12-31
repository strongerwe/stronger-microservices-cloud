package io.stronger.excel.dict.spi;

import io.stronger.excel.dict.model.DictOption;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按当前授权和语言一次提供所有请求类型的完整有序候选
 *
 * <p>类型：interface；源文件：ExcelDictOptionsProvider.java</p>
 * <p>创建时间：2026/12/31 17:44</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@FunctionalInterface
public interface ExcelDictOptionsProvider {

    /**
     * 只读类型集合不含系统类型。无候选时须显式返回空列表，加载失败应抛出异常。
     */
    Map<String, List<DictOption>> loadOptions(final Set<String> types);
}
