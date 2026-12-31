package io.stronger.excel.model;

import java.util.List;

/**
 * 交付给应用的只读批次，批号和工作表行号均从一开始
 *
 * <p>类型：record；源文件：ExcelBatch.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record ExcelBatch<T>(int number, List<Row<T>> rows) {

    public ExcelBatch {
        rows = List.copyOf(rows);
        if (number < 1 || rows.isEmpty()) {
            throw new IllegalArgumentException("批号必须为正且批次不能为空");
        }
    }

    public int firstRow() {
        return rows.getFirst().rowNumber();
    }

    public int lastRow() {
        return rows.getLast().rowNumber();
    }

    /**
     * 保留行对象在工作表中的物理位置
     *
     * <p>类型：record；源文件：ExcelBatch.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public record Row<T>(int rowNumber, T value) {
    }
}
