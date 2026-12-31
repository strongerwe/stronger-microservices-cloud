package io.stronger.excel.spring.exception;

/**
 * 标识下载适配故障及发生时的响应提交状态
 *
 * <p>类型：class；源文件：ExcelDownloadException.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelDownloadException extends RuntimeException {

    private final Stage stage;
    private final boolean responseCommitted;

    /**
     * 记录下载失败时的处理阶段和响应状态。
     *
     * @param stage             首次发生故障的阶段
     * @param responseCommitted 捕获故障时 HTTP 响应是否已提交
     * @param cause             导致本次下载失败的原始异常
     */
    public ExcelDownloadException(final Stage stage, final boolean responseCommitted, final Throwable cause) {
        super("Excel 下载失败，阶段 " + stage, cause);
        this.stage = stage;
        this.responseCommitted = responseCommitted;
    }

    /**
     * 判断故障发生在生成附件、传输文件还是发送后清理期间。
     *
     * @return 下载失败的阶段
     */
    public Stage stage() {
        return stage;
    }

    /**
     * 获取故障时的响应提交状态。已提交时不能重置响应或追加错误正文。
     *
     * @return 响应已提交时返回 {@code true}，客户端是否收齐文件仍需另行确认
     */
    public boolean responseCommitted() {
        return responseCommitted;
    }

    /**
     * 标识暂存、传输和发送后清理阶段
     *
     * <p>类型：enum；源文件：ExcelDownloadException.java</p>
     * <p>创建时间：2026/12/31 22:17</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Stage {
        STAGE, TRANSFER, CLEANUP
    }
}
