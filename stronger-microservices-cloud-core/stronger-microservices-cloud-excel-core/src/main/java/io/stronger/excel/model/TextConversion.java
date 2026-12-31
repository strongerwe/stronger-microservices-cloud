package io.stronger.excel.model;

/**
 * 文本列组的转换结果，成功时允许空值，失败时定位到组内物理列
 *
 * <p>类型：record；源文件：TextConversion.java</p>
 * <p>创建时间：2026/12/31 17:43</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record TextConversion(String value, ValidationError error) {

    public TextConversion {
        if (value != null && error != null) {
            throw new IllegalArgumentException("转换结果不能同时包含值和错误");
        }
    }
}
