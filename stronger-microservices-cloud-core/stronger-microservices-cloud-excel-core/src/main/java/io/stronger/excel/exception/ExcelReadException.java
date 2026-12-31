package io.stronger.excel.exception;

import io.stronger.excel.model.ReadReport;

/**
 * 携带失败阶段和已确认进度的读取异常
 *
 * <p>类型：class；源文件：ExcelReadException.java</p>
 * <p>创建时间：2026/12/31 15:53</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelReadException extends RuntimeException {

    private final Stage stage;
    private final ReadReport report;
    private final BatchInfo batch;

    public ExcelReadException(final Stage stage, final ReadReport report,
                              final BatchInfo batch, final Throwable cause) {
        super("Excel 读取失败，阶段 " + stage + "，已确认 " + report.acknowledgedRows() + " 行", cause);
        this.stage = stage;
        this.report = report;
        this.batch = batch;
    }

    public Stage stage() {
        return stage;
    }

    public ReadReport report() {
        return report;
    }

    /** 未进入批次或批次已经确认时返回 null。 */
    public BatchInfo batch() {
        return batch;
    }

    /**
     * 标识读取失败的步骤
     *
     * <p>类型：enum；源文件：ExcelReadException.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Stage {
        INPUT, INPUT_LIMIT, FORMAT, MAPPING, VALIDATE, CONSUME, CLEANUP
    }

    /**
     * 表示出错批次尚未交付或业务结果未知
     *
     * <p>类型：enum；源文件：ExcelReadException.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Delivery {
        NOT_DELIVERED, UNKNOWN
    }

    /**
     * 出错批次已知的范围及交付状态
     *
     * <p>类型：record；源文件：ExcelReadException.java</p>
     * <p>创建时间：2026/12/31 15:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public record BatchInfo(int number, int firstRow, int lastRow, Delivery delivery) {
    }
}
