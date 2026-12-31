package io.stronger.excel.model;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 在一个字符串属性与一至两个连续文本列之间转换，列表中的空位为 null
 *
 * <p>类型：record；源文件：TextGroup.java</p>
 * <p>创建时间：2026/12/31 17:43</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record TextGroup(List<String> headers, Function<String, List<String>> encode,
                        Function<List<String>, TextConversion> decode, Dropdown dropdown) {

    public TextGroup {
        headers = List.copyOf(headers);
        if (headers.isEmpty() || headers.size() > 2 || (dropdown != null && headers.size() != 1)) {
            throw new IllegalArgumentException("文本列组只支持一至两列，下拉只支持单列");
        }
        Objects.requireNonNull(encode);
        Objects.requireNonNull(decode);
    }
}
