package io.stronger.excel.model;

/**
 * 按次指定批大小、表头后的物理行位上限和坏行上限
 *
 * <p>类型：record；源文件：ReadOptions.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record ReadOptions(int batchSize, int maxRows, int maxErrors) {

    public ReadOptions {
        if (batchSize < 1 || batchSize > maxRows || maxErrors < 1) {
            throw new IllegalArgumentException("各限额必须为正，批大小不能超过行数上限");
        }
    }

    public static ReadOptions defaults() {
        return new ReadOptions(1_000, 100_000, 100);
    }
}
