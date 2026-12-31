package io.stronger.excel.spring.web;

import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.spring.StrongerExcel;
import io.stronger.excel.spring.exception.ExcelDownloadException;
import io.stronger.excel.spring.exception.ExcelDownloadException.Stage;
import io.stronger.excel.spring.exception.ExcelMappingException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 在完整生成工作簿并关闭查询流后向 Servlet 响应发送附件
 *
 * <p>类型：class；源文件：DefaultExcelDownloads.java</p>
 * <p>创建时间：2026/12/31 22:18</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class DefaultExcelDownloads implements ExcelDownloads {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private final StrongerExcel excel;
    private final StagedFile.Factory files;

    /**
     * 创建使用 JVM 临时目录暂存附件的下载服务。
     *
     * @param excel 负责生成模板和写出数据的读写服务
     */
    public DefaultExcelDownloads(final StrongerExcel excel) {
        this(excel, () -> new StagedFile(Files.createTempFile("stronger-excel-", ".xlsx")));
    }

    /**
     * 使用指定的暂存文件工厂创建下载服务。
     *
     * @param excel 负责生成模板和写出数据的读写服务
     * @param files 每次下载分配一个独立暂存文件的工厂
     */
    DefaultExcelDownloads(final StrongerExcel excel, final StagedFile.Factory files) {
        this.excel = Objects.requireNonNull(excel);
        this.files = files;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <T> void template(final HttpServletResponse response, final String filename, final Class<T> model) {
        Objects.requireNonNull(model);
        send(response, filename, output -> excel.writeTemplate(output, model));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public <T> void export(final HttpServletResponse response, final String filename, final Class<T> model,
                           final Supplier<Stream<T>> factory) {
        Objects.requireNonNull(model);
        Objects.requireNonNull(factory);
        send(response, filename, output -> {
            try (final var rows = new LazyRows<>(factory)) {
                excel.write(output, model, rows);
            }
        });
    }

    /**
     * 先生成完整暂存文件，关闭写入资源后再设置附件头并发送，退出时尝试删除暂存文件。
     *
     * @param response 接收附件的 HTTP 响应，发送前会再次检查提交状态
     * @param filename 用于生成附件头的下载名，不参与磁盘路径拼接
     * @param write    将模板或数据写入暂存流的回调，暂存流由本方法关闭
     * @throws ExcelDownloadException 暂存、传输或清理失败，异常中记录故障阶段和响应提交状态
     */
    private void send(final HttpServletResponse response, final String filename, final Consumer<OutputStream> write) {
        final String disposition = disposition(filename);
        ensureAvailable(response);
        Stage stage = Stage.STAGE;
        try (final var file = files.create()) {
            try (final var output = file.output()) {
                write.accept(output);
            }
            try (final var input = Files.newInputStream(file.path())) {
                final long length = Files.size(file.path());
                ensureAvailable(response);
                stage = Stage.TRANSFER;
                response.setContentType(XLSX);
                response.setContentLengthLong(length);
                response.setHeader("Content-Disposition", disposition);
                final var stream = response.getOutputStream();
                input.transferTo(stream);
                stream.flush();
                stage = Stage.CLEANUP;
            }
        } catch (final ExcelMappingException | ExcelDictException | ExcelWriteException failure) {
            throw failure;
        } catch (final IOException | RuntimeException failure) {
            if (stage == Stage.STAGE && failure instanceof IllegalStateException state
                    && (state.getCause() instanceof NoUniqueBeanDefinitionException || response.isCommitted())) {
                // 保留业务提供方歧义与响应已提交的诊断。
                throw state;
            }
            throw new ExcelDownloadException(stage, response.isCommitted(), failure);
        }
    }

    /**
     * 在生成文件和发送附件前检查响应状态。
     *
     * @param response 当前请求的 HTTP 响应
     * @throws IllegalStateException 响应已提交，无法设置附件头
     */
    private static void ensureAvailable(final HttpServletResponse response) {
        if (response.isCommitted()) {
            throw new IllegalStateException("响应已提交");
        }
    }

    /**
     * 校验下载名并统一为小写 {@code .xlsx} 后缀。
     *
     * @param filename 无点的基础名，可带一个大小写不限的 {@code .xlsx} 后缀
     * @return 包含 ASCII 备用名和 UTF-8 编码文件名的 {@code Content-Disposition} 响应头值
     * @throws IllegalArgumentException 文件名为空、含控制字符或路径分隔符，或后缀不合法
     */
    private static String disposition(final String filename) {
        if (filename == null || filename.chars().anyMatch(Character::isISOControl)
                || filename.contains("/") || filename.contains("\\")) {
            throw new IllegalArgumentException("附件名称无效");
        }
        final String name = filename.strip();
        final String base = name.regionMatches(true, name.length() - 5, ".xlsx", 0, 5)
                ? name.substring(0, name.length() - 5).stripTrailing() : name;
        if (base.isBlank() || base.contains(".")) {
            throw new IllegalArgumentException("请使用无点的文件名，可添加一个 .xlsx 后缀");
        }
        final String encoded = URLEncoder.encode(base + ".xlsx", StandardCharsets.UTF_8)
                .replace("+", "%20").replace("*", "%2A");
        return "attachment; filename=\"download.xlsx\"; filename*=UTF-8''" + encoded;
    }
}
