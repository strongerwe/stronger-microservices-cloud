package io.stronger.excel.model;

import java.util.List;

/**
 * 绑定同源复用标识和有序的下拉文本，空列表仅用于导入
 *
 * <p>类型：record；源文件：Dropdown.java</p>
 * <p>创建时间：2026/12/31 17:43</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record Dropdown(String source, List<String> options) {

    public Dropdown {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("下拉来源不能为空");
        }
        options = List.copyOf(options);
    }
}
