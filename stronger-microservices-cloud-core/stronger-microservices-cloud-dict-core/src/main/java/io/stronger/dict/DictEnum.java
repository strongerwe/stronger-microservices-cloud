package io.stronger.dict;

/**
 * 为程序维护的系统字典枚举提供稳定编码和固定标签
 *
 * <p>类型：interface；源文件：DictEnum.java</p>
 * <p>创建时间：2026/12/30 19:09</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public interface DictEnum {

    /**
     * 返回同一字典类型内唯一的原始编码。
     */
    String getCode();

    /**
     * 返回固定的展示标签，允许不同编码使用相同标签。
     */
    String getLabel();
}
