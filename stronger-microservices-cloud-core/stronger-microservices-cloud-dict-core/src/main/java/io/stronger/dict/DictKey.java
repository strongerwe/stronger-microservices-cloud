package io.stronger.dict;

/**
 * 以字典类型和原始编码共同标识一个字典项
 *
 * <p>类型：record；源文件：DictKey.java</p>
 * <p>创建时间：2026/12/30 19:07</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public record DictKey(String type, String code) {
}
