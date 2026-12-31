package example.excelstarter;

import io.stronger.excel.exception.ExcelReadException;
import io.stronger.excel.model.ReadReport;
import io.stronger.excel.model.ValidationError;
import io.stronger.excel.spring.StrongerExcel;
import io.stronger.excel.spring.exception.ExcelDownloadException;
import io.stronger.excel.spring.web.ExcelDownloads;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * 演示模板、按需导出、原码回读和保存结果未知的处理
 *
 * <p>类型：class；源文件：OrderController.java</p>
 * <p>创建时间：2026/12/31 22:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@RestController
@RequestMapping("/orders")
@ConditionalOnProperty(prefix = "stronger.excel", name = {"enabled", "web.enabled"},
        havingValue = "true", matchIfMissing = true)
public class OrderController {

    private static final Logger LOG = LoggerFactory.getLogger(OrderController.class);
    private final StrongerExcel excel;
    private final ExcelDownloads downloads;

    public OrderController(final StrongerExcel excel, final ExcelDownloads downloads) {
        this.excel = excel;
        this.downloads = downloads;
    }

    @GetMapping("/template")
    public void template(final HttpServletResponse response) {
        downloads.template(response, "订单模板", OrderRow.class);
    }

    @GetMapping("/export")
    public void export(final HttpServletResponse response, @RequestParam(defaultValue = "2") final int count) {
        if (count < 1 || count > 100_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        downloads.export(response, "订单.xlsx", OrderRow.class,
                () -> IntStream.rangeClosed(1, count).mapToObj(OrderController::order));
    }

    @ExceptionHandler(ExcelDownloadException.class)
    public void downloadFailure(final ExcelDownloadException error, final HttpServletResponse response) {
        LOG.error("订单下载失败，阶段 {}，故障时响应已提交 {}", error.stage(), error.responseCommitted());
        // 已经开始发送的附件不能追加 JSON，也不能据此自动重发。
        if (!response.isCommitted() && error.stage() != ExcelDownloadException.Stage.CLEANUP) {
            response.reset();
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    private static OrderRow order(final int index) {
        final var row = new OrderRow();
        row.setOrderNo("00" + index);
        row.setChannel(index % 2 == 1 ? "02" : "03");
        row.setStatus("01");
        row.setOriginalChannel("01");
        return row;
    }

    @PostMapping("/import")
    public ResponseEntity<Result> read(@RequestParam final MultipartFile file,
                                       @RequestParam(defaultValue = "false") final boolean failThird) throws IOException {
        final var channels = new ArrayList<String>();
        try (final var input = file.getInputStream()) {
            final var report = excel.read(input, OrderRow.class, (row, number) -> row.getChannel() == null
                    ? new ValidationError("渠道", "REQUIRED", "请选择渠道") : null, batch -> {
                if (failThird && batch.number() == 3) {
                    throw new IllegalStateException("模拟第三批保存超时");
                }
                // 真实应用在这里同步保存整批。示例只保留前两条原码供核对。
                for (final var row : batch.rows()) {
                    if (channels.size() < 2) {
                        channels.add(row.value().getChannel());
                    }
                }
            });
            return ResponseEntity.ok(new Result(report.status(), report, channels, null, null));
        } catch (final ExcelReadException failure) {
            final var status = switch (failure.stage()) {
                case CONSUME -> HttpStatus.CONFLICT;
                case FORMAT, INPUT_LIMIT -> HttpStatus.BAD_REQUEST;
                default -> HttpStatus.INTERNAL_SERVER_ERROR;
            };
            return ResponseEntity.status(status).body(new Result(failure.report().status(),
                    failure.report(), channels, failure.stage(), failure.batch()));
        }
    }

    /**
     * 展示已确认进度、前两条渠道原码及异常批次范围
     *
     * <p>类型：record；源文件：OrderController.java</p>
     * <p>创建时间：2026/12/31 22:27</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public record Result(ReadReport.Status status, ReadReport report, List<String> channels,
                         ExcelReadException.Stage stage, ExcelReadException.BatchInfo batch) {
    }
}
