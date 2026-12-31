package io.stronger.excel.exception;

/**
 * 标明导出失败阶段和已写入工作簿的完整数据行数
 *
 * <p>类型：class；源文件：ExcelWriteException.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelWriteException extends RuntimeException {

    private final Stage stage;
    private final int processedRows;

    public ExcelWriteException(final Stage stage, final int processedRows, final Throwable cause) {
        super("Excel 导出失败，阶段 " + stage + "，已处理 " + processedRows + " 行", cause);
        this.stage = stage;
        this.processedRows = processedRows;
    }

    public Stage stage() {
        return stage;
    }

    public int processedRows() {
        return processedRows;
    }

    /**
     * 标识工作簿初始化、取数、写入和资源释放阶段
     *
     * <p>类型：enum；源文件：ExcelWriteException.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Stage {
        WORKBOOK, FETCH, CONVERT, ROW_LIMIT, WRITE, CLEANUP
    }
}
