package io.stronger.excel.spring.web;

import example.excel.Samples.Order;
import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import io.stronger.excel.exception.ExcelWriteException;
import io.stronger.excel.spring.exception.ExcelDownloadException;
import io.stronger.excel.spring.mapping.DefaultStrongerExcel;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static io.stronger.excel.spring.exception.ExcelDownloadException.Stage.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证附件协议、发布时点、查询流和暂存文件的清理责任
 *
 * <p>类型：class；源文件：DownloadTest.java</p>
 * <p>创建时间：2026/12/31 22:25</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
class DownloadTest {

    @TempDir
    Path directory;
    private final List<String> events = new ArrayList<>();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ExcelDictOptionsProvider provider = types -> {
        events.add("options");
        return Map.of("channel", List.of(new DictOption("02", "门店")));
    };

    private ExcelDownloads downloads(final ExcelDictOptionsProvider options, final StagedFile.Factory factory) {
        final var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("source", options);
        return new DefaultExcelDownloads(
                new DefaultStrongerExcel(beans.getBeanProvider(ExcelDictOptionsProvider.class)), factory);
    }

    private StagedFile file() throws IOException {
        return new StagedFile(Files.createTempFile(directory, "test-", ".xlsx"));
    }

    private void clean() throws IOException {
        try (final var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    private void unpublished() throws IOException {
        assertTrue(response.getHeaderNames().isEmpty());
        assertEquals(0, response.getContentAsByteArray().length);
        clean();
    }

    @Test
    void rejectsNamesAndCommittedResponseBeforeGeneration() throws IOException {
        final var downloads = downloads(provider, () -> fail());
        for (final var name : List.of("", " ", ".xlsx", "a.xls", "a.XLSX.xlsx", "a.b.xlsx",
                "a/b", "a\\b", "a\r\n", "a\u007f")) {
            assertThrows(IllegalArgumentException.class,
                    () -> downloads.export(response, name, Order.class, () -> fail()));
        }
        response.setCommitted(true);
        assertThrows(IllegalStateException.class,
                () -> downloads.export(response, "订单", Order.class, () -> fail()));
        assertTrue(events.isEmpty());
        unpublished();
    }

    @Test
    void publishesOnlyAfterClosingBothStreams() throws IOException {
        final var downloads = downloads(provider, () -> new StagedFile(file().path()) {
            @Override
            OutputStream output() throws IOException {
                return new FilterOutputStream(super.output()) {
                    @Override
                    public void close() throws IOException {
                        super.close();
                        events.add("file-close");
                    }
                };
            }
        });
        for (final var name : List.of("订单", "订单.xlsx", "订单.XLSX")) {
            events.clear();
            final var target = new MockHttpServletResponse() {
                @Override
                public void setContentType(final String value) {
                    events.add("headers");
                    super.setContentType(value);
                }
            };
            downloads.export(target, name, Order.class, () -> {
                events.add("open");
                return Stream.of(new Order()).onClose(() -> events.add("stream-close"));
            });
            assertEquals(List.of("options", "open", "stream-close", "file-close", "headers"), events);
            assertEquals("attachment; filename=\"download.xlsx\"; filename*=UTF-8''%E8%AE%A2%E5%8D%95.xlsx",
                    target.getHeader("Content-Disposition"));
            assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", target.getContentType());
            assertEquals(target.getContentAsByteArray().length, target.getContentLengthLong());
            assertThat(target.getContentAsByteArray()).startsWith((byte) 'P', (byte) 'K');
            clean();
        }
        events.clear();
        downloads.template(response, "订单 模板", Order.class);
        assertThat(response.getHeader("Content-Disposition")).contains("%20");
        assertEquals(List.of("options", "file-close"), events);
        clean();
    }

    @Test
    void closesEvenEmptySourceAndRechecksCommit() throws IOException {
        final var downloads = downloads(provider, this::file);
        final var calls = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> downloads.export(response, "订单", Order.class,
                () -> Stream.<Order>empty().onClose(() -> {
                    calls.incrementAndGet();
                    response.setCommitted(true);
                })));
        assertEquals(1, calls.get());
        unpublished();
    }

    @Test
    void preservesGenerationFailureAndSubsequentCleanupErrors() throws IOException {
        final var bad = downloads(types -> { throw new IllegalStateException(); }, this::file);
        assertThrows(ExcelDictException.class, () -> bad.export(response, "订单", Order.class, () -> fail()));
        final var failure = new IllegalStateException("fetch");
        final var close = new IllegalStateException("stream-close");
        final var downloads = downloads(provider, this::file);
        final var write = assertThrows(ExcelWriteException.class, () -> downloads.export(response, "订单", Order.class,
                () -> Stream.of(new Order()).peek(v -> { throw failure; }).onClose(() -> { throw close; })));
        assertEquals(ExcelWriteException.Stage.FETCH, write.stage());
        assertSame(failure, write.getCause());
        assertArrayEquals(new Throwable[]{close}, write.getSuppressed());
        final var stream = assertThrows(ExcelDownloadException.class, () -> downloads.export(response,
                "订单", Order.class, () -> Stream.<Order>empty().onClose(() -> { throw close; })));
        assertEquals(STAGE, stream.stage());
        assertSame(close, stream.getCause());
        assertFalse(stream.responseCommitted());
        final var order = new Order();
        order.setChannel("99");
        final var calls = new AtomicInteger();
        final var convert = assertThrows(ExcelWriteException.class, () -> downloads.export(response, "订单",
                Order.class, () -> Stream.of(order).onClose(calls::incrementAndGet)));
        assertEquals(ExcelWriteException.Stage.CONVERT, convert.stage());
        assertEquals(1, calls.get());
        unpublished();
    }

    @Test
    void reportsCreationWriteAndCloseFailures() throws IOException {
        final var disk = new IOException("disk");
        final var create = downloads(provider, () -> { throw disk; });
        final var stage = assertThrows(ExcelDownloadException.class,
                () -> create.export(response, "订单", Order.class, () -> fail()));
        assertEquals(STAGE, stage.stage());
        assertSame(disk, stage.getCause());
        for (final boolean onWrite : List.of(false, true)) {
            final var broken = downloads(provider, () -> new StagedFile(file().path()) {
                @Override
                OutputStream output() {
                    return new OutputStream() {
                        @Override
                        public void write(final int b) throws IOException {
                            if (onWrite) {
                                throw new IOException("disk full");
                            }
                        }

                        @Override
                        public void close() throws IOException {
                            throw disk;
                        }
                    };
                }
            });
            if (onWrite) {
                final var failure = assertThrows(ExcelWriteException.class,
                        () -> broken.template(response, "订单", Order.class));
                assertEquals(ExcelWriteException.Stage.WRITE, failure.stage());
                assertThat(failure.getSuppressed()).contains(disk);
            } else {
                final var failure = assertThrows(ExcelDownloadException.class,
                        () -> broken.template(response, "订单", Order.class));
                assertEquals(STAGE, failure.stage());
                assertSame(disk, failure.getCause());
            }
            unpublished();
        }
    }

    @Test
    void stopsAtDisconnectAndKeepsDeletionFailure() throws IOException {
        final var deleted = new IOException("delete");
        final var downloads = downloads(provider, () -> new StagedFile(file().path()) {
            @Override
            public void close() throws IOException {
                super.close();
                throw deleted;
            }
        });
        final var disconnect = new IOException("disconnect");
        final var bytes = new AtomicInteger();
        final var target = new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                return new ServletOutputStream() {
                    @Override
                    public boolean isReady() { return true; }

                    @Override
                    public void setWriteListener(final WriteListener listener) { fail(); }

                    @Override
                    public void close() { fail(); }

                    @Override
                    public void write(final int value) throws IOException {
                        if (bytes.incrementAndGet() >= 10) {
                            setCommitted(true);
                            throw disconnect;
                        }
                    }
                };
            }
        };
        final var error = assertThrows(ExcelDownloadException.class,
                () -> downloads.template(target, "订单", Order.class));
        assertEquals(TRANSFER, error.stage());
        assertTrue(error.responseCommitted());
        assertSame(disconnect, error.getCause());
        assertArrayEquals(new Throwable[]{deleted}, error.getCause().getSuppressed());
        assertEquals(10, bytes.get());
        final var cleanup = assertThrows(ExcelDownloadException.class,
                () -> downloads.template(response, "订单", Order.class));
        assertEquals(CLEANUP, cleanup.stage());
        assertSame(deleted, cleanup.getCause());
        assertTrue(cleanup.responseCommitted());
        assertTrue(response.getContentAsByteArray().length > 0);
        clean();
    }
}
