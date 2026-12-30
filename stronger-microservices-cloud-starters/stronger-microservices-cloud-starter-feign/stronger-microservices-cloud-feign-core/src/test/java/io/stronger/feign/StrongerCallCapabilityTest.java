package io.stronger.feign;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import feign.Feign;
import feign.RequestLine;
import feign.Response;
import feign.Retryer;
import feign.codec.Decoder;
import io.stronger.common.WrapperResponse;
import io.stronger.common.exception.BizRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static io.stronger.feign.RemoteCallException.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证同步 Feign 分派、单次解码和失败边界
 *
 * <p>类型：class；源文件：StrongerCallCapabilityTest.java</p>
 * <p>创建时间：2026/12/30 14:56</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
class StrongerCallCapabilityTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(StrongerCallCapability.class);
    private final ListAppender<ILoggingEvent> events = new ListAppender<>();
    private final AtomicInteger requests = new AtomicInteger();

    /**
     * 声明不同返回类型及本地默认方法的测试客户端
     *
     * <p>类型：interface；源文件：StrongerCallCapabilityTest.java</p>
     * <p>创建时间：2026/12/30 14:56</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    interface Inventory {
        @RequestLine("GET /stock?token=demo-sensitive")
        WrapperResponse<List<String>> stock();

        @RequestLine("GET /count")
        String count();

        @RequestLine("GET /ping")
        void ping();

        default WrapperResponse<List<String>> viaDefault() {
            return stock();
        }
    }

    @BeforeEach
    void attach() {
        events.start();
        logger.addAppender(events);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(events);
        events.stop();
    }

    private Feign.Builder client(final Decoder decoder) {
        return Feign.builder().retryer(Retryer.NEVER_RETRY)
                .addCapability(new StrongerCallCapability("stockRead", true, failure -> failure))
                .decoder(decoder)
                .client((request, options) -> {
                    requests.incrementAndGet();
                    final byte[] bytes = "one-shot".getBytes(StandardCharsets.UTF_8);
                    return Response.builder().request(request).status(request.url().endsWith("count") ? 201 : 200)
                            .body(new ByteArrayInputStream(bytes), bytes.length).build();
                });
    }

    private Inventory target(final Feign.Builder builder) {
        return builder.target(Inventory.class, "http://inventory.invalid");
    }

    private String message(final int index) {
        return events.list.get(index).getFormattedMessage();
    }

    @Test
    void usesTheCommonSuccessContractAndPreservesData() {
        final var data = List.of("SKU");
        final var response = WrapperResponse.success(data);
        assertEquals("0", response.code());
        assertEquals("SUCCESS", response.message());
        assertSame(data, response.data());
    }

    @Test
    void treatsOkAsABusinessCodeEvenWhenTheMessageSaysSuccess() {
        final var api = target(client((response, type) -> new WrapperResponse<>("OK", "SUCCESS", null)));
        final var failure = assertThrows(RemoteCallException.class, api::stock);
        assertEquals(BUSINESS, failure.getKind());
        assertEquals("OK", failure.getBusinessCode());
        assertEquals(200, failure.getStatus());
    }

    @Test
    void preservesDefaultMethodAndConsumesBodyOnce() {
        final var calls = new AtomicInteger();
        final var result = WrapperResponse.success(List.of("SKU"));
        final var api = target(client((response, type) -> {
            assertFalse(response.body().isRepeatable());
            assertEquals("one-shot", new String(response.body().asInputStream().readAllBytes(), StandardCharsets.UTF_8));
            assertTrue(type.getTypeName().contains("List<java.lang.String>"));
            calls.incrementAndGet();
            return result;
        }));
        assertEquals(api, api);
        assertSame(result, api.viaDefault());
        assertEquals(1, calls.get());
        assertEquals(1, requests.get());
        assertEquals(1, events.list.size());
        assertTrue(message(0).contains("method=stock status=200 outcome=OK"));
        assertFalse(message(0).contains("demo-sensitive"));
    }

    @Test
    void restoresOuterStateWhenDecoderCallsAnotherMethod() {
        final var api = new AtomicReference<Inventory>();
        api.set(target(client((response, type) -> {
            if (type == String.class) {
                return "3";
            }
            return WrapperResponse.success(List.of(api.get().count()));
        })));
        assertEquals(List.of("3"), api.get().stock().data());
        assertEquals(2, events.list.size());
        assertTrue(message(0).contains("method=count status=201"));
        assertTrue(message(1).contains("method=stock status=200"));
    }

    @Test
    void preservesBusinessExceptionsFromHostDecoderAndErrorDecoder() {
        final var rejection = new BizRuntimeException("STOCK", "demo-sensitive");
        final var api = target(client((response, type) -> { throw rejection; }));
        assertSame(rejection, assertThrows(BizRuntimeException.class, api::stock));
        final var error = target(client((response, type) -> fail("unexpected decode"))
                .client((request, options) -> Response.builder().request(request).status(409).build())
                .errorDecoder((key, response) -> rejection));
        assertSame(rejection, assertThrows(BizRuntimeException.class, error::stock));
        assertEquals(2, events.list.size());
        assertFalse(message(0).contains("demo-sensitive"));
        assertFalse(message(1).contains("demo-sensitive"));
    }

    @Test
    void onlyClassifiesDeclaredWrappersAndRequiredEmptyValues() {
        final var ok = target(client((response, type) -> WrapperResponse.success(null)));
        assertNull(ok.stock().data());
        final var invalid = target(client((response, type) -> new WrapperResponse<>(" ", "ignored", null)));
        assertEquals(DECODE, assertThrows(RemoteCallException.class, invalid::stock).getKind());
        final var empty = target(client((response, type) -> null));
        assertEquals(EMPTY, assertThrows(RemoteCallException.class, empty::count).getKind());
        assertDoesNotThrow(empty::ping);
    }

    @Test
    void hidesRemoteMessagesAndUnsafeBusinessCodes() {
        final String code = "OUT\nsecret=demo-sensitive";
        final var api = target(client((response, type) -> new WrapperResponse<>(code, "demo-sensitive", null)));
        final var failure = assertThrows(RemoteCallException.class, api::stock);
        assertEquals(BUSINESS, failure.getKind());
        assertEquals(code, failure.getBusinessCode());
        assertEquals(200, failure.getStatus());
        assertFalse(failure.getMessage().contains("demo-sensitive"));
        assertFalse(message(0).contains("demo-sensitive"));
        assertFalse(message(0).contains("\n"));
    }

    @Test
    void reportsTransportAndTimeoutWithoutInventingAnHttpStatus() {
        for (final IOException cause : List.of(new ConnectException(), new SocketTimeoutException())) {
            final var api = target(client((response, type) -> null).client((request, options) -> {
                requests.incrementAndGet();
                throw cause;
            }));
            final var failure = assertThrows(RemoteCallException.class, api::stock);
            assertEquals(cause instanceof SocketTimeoutException ? TIMEOUT : TRANSPORT, failure.getKind());
            assertNull(failure.getStatus());
            assertSame(cause, failure.getCause().getCause());
            assertFalse(failure.getMessage().contains("demo-sensitive"));
        }
        assertEquals(2, requests.get());
        assertTrue(message(0).contains("status=-"));
        final var slowBody = target(client((response, type) -> { throw new SocketTimeoutException(); }));
        final var timeout = assertThrows(RemoteCallException.class, slowBody::stock);
        assertEquals(TIMEOUT, timeout.getKind());
        assertEquals(200, timeout.getStatus());
    }
}
