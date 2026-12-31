package io.stronger.excel.spring.web;

import jakarta.servlet.http.HttpServletResponse;

import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 生成完整工作簿后发送附件，由容器关闭响应流
 *
 * <p>类型：interface；源文件：ExcelDownloads.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public interface ExcelDownloads {

    /**
     * 下载仅含表头的 XLSX 模板。下拉列会将全部候选写入隐藏表，下载前需确认收件人有权查看。
     *
     * @param response 尚未写入或提交的 HTTP 响应，响应流由容器关闭
     * @param filename 附件名，使用无点的基础名，可带一个 {@code .xlsx} 后缀
     * @param model    声明工作表、表头和字典来源的模型类
     * @param <T>      模板对应的行类型
     * @throws IllegalArgumentException 附件名不合法
     * @throws IllegalStateException 响应已提交或无法唯一选定业务字典提供方
     * @throws io.stronger.excel.spring.exception.ExcelDownloadException 暂存、发送或清理附件失败
     */
    <T> void template(final HttpServletResponse response, final String filename, final Class<T> model);

    /**
     * 按数据流的顺序导出 XLSX。工作簿生成完毕且数据流成功关闭后才发送附件。
     *
     * @param response 尚未写入或提交的 HTTP 响应，响应流由容器关闭
     * @param filename 附件名，使用无点的基础名，可带一个 {@code .xlsx} 后缀
     * @param model    定义导出列及字典转换规则的模型类
     * @param factory  数据流工厂，字典候选准备完成后才调用。每次须返回新流，由下载服务关闭
     * @param <T>      数据流中的行类型
     * @throws IllegalArgumentException 附件名不合法
     * @throws IllegalStateException 响应已提交或无法唯一选定业务字典提供方
     * @throws io.stronger.excel.exception.ExcelWriteException 取数、转换或写出工作簿失败
     * @throws io.stronger.excel.spring.exception.ExcelDownloadException 暂存、发送或清理附件失败
     */
    <T> void export(final HttpServletResponse response, final String filename, final Class<T> model,
                    final Supplier<Stream<T>> factory);
}
