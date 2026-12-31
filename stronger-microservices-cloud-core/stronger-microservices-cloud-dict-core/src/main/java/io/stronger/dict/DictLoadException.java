package io.stronger.dict;

/**
 * 表示字典加载失败或提供方返回的数据不符合批量查询契约
 *
 * <p>类型：class；源文件：DictLoadException.java</p>
 * <p>创建时间：2026/12/30 19:07</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public final class DictLoadException extends RuntimeException {

    public DictLoadException(final String message) {
        super(message);
    }

    public DictLoadException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
