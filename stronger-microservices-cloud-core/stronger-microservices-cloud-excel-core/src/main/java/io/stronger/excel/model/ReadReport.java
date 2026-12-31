package io.stronger.excel.model;

import java.util.List;

/**
 * 导入结束或中断时的进度快照，只有正常返回的批次才计入确认数
 *
 * <p>类型：record；源文件：ReadReport.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public record ReadReport(Reason reason, int checkedRows, int validRows, int acknowledgedBatches,
                         int acknowledgedRows, Integer lastAcknowledgedRow, List<RowError> errors) {

    public ReadReport {
        errors = List.copyOf(errors);
    }

    public int invalidRows() {
        return errors.size();
    }

    public Status status() {
        return switch (reason) {
            case END_OF_FILE -> Status.COMPLETED;
            case INVALID_ROWS -> Status.INVALID;
            case ROW_LIMIT, ERROR_LIMIT -> Status.LIMIT_REACHED;
            case FAILURE -> Status.FAILED;
        };
    }

    /**
     * 区分正常完成、数据拒绝、触及限额和异常快照
     *
     * <p>类型：enum；源文件：ReadReport.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Status {
        COMPLETED, INVALID, LIMIT_REACHED, FAILED
    }

    /**
     * 记录导入停止的具体原因
     *
     * <p>类型：enum；源文件：ReadReport.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Reason {
        END_OF_FILE, INVALID_ROWS, ROW_LIMIT, ERROR_LIMIT, FAILURE
    }

    /**
     * 定位工作表中的首个列错误
     *
     * <p>类型：record；源文件：ReadReport.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public record RowError(int rowNumber, int columnNumber, ValidationError error) {
    }
}
