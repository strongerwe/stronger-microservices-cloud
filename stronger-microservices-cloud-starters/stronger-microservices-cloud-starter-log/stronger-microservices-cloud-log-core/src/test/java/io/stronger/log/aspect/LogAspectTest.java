package io.stronger.log.aspect;

import com.alibaba.fastjson2.JSON;
import io.stronger.common.WrapperResponse;
import io.stronger.common.exception.BizException;
import io.stronger.common.exception.BizRuntimeException;
import io.stronger.log.annotation.AopLog;
import io.stronger.log.enums.BusinessStatus;
import io.stronger.log.enums.BusinessType;
import io.stronger.log.event.OperationLogEvent;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证操作日志采集和业务调用隔离
 *
 * <p>类型：class；源文件：LogAspectTest.java</p>
 * <p>创建时间：2026/12/26 23:26</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/26
 */
class LogAspectTest {

    private final RecordingAspect aspect = new RecordingAspect();
    private final Controller controller = proxy();

    private Controller proxy() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new Controller());
        factory.addAspect(aspect);
        return factory.getProxy();
    }

    private MockHttpServletRequest request(final String method, final String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void excludesBoundHeadersAndCookiesRegardlessOfArgumentNames() {
        request("GET", "/header");
        assertEquals("secret-header", controller.header("secret-header", "secret-cookie", "visible"));
        String params = aspect.onlyLog().requestData();
        assertTrue(params.contains("visible"));
        assertFalse(params.contains("secret-"));
    }

    @Test
    void disabledResponseNeverStoresExceptionText() {
        assertThrows(BizRuntimeException.class, controller::hiddenFailure);
        assertFalse(aspect.onlyLog().toString().contains("secret-message"));
        assertNull(aspect.onlyLog().businessCode());
        assertNull(aspect.onlyLog().responseData());
    }

    @Test
    void filtersBindingAliasesAndTheRequestPathBeforeSaving() {
        final var request = request("POST", "/accounts/private-id");
        request.addParameter("login", "private-login");
        request.addParameter("mode", "visible");
        request.setAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern", "/accounts/{id}");
        controller.aliases("private-id", "private-login");
        final var event = aspect.onlyLog();
        assertEquals("/accounts/{id}", event.requestUrl());
        assertEquals(Map.of("mode", "visible"), JSON.parseObject(event.requestData()));
        assertFalse(event.toString().contains("private-"));
    }

    @Test
    void filtersNestedValuesWithoutReadingStreamsOrChangingTheResult() {
        final var stream = new ByteArrayInputStream(new byte[]{1, 2, 3});
        final var bean = new Account("alice", "private-password", "private-token");
        final var input = Map.of("rows", List.of(Map.of("bean", bean, "mobile", "private-phone")),
                "file", stream, "problem", new IllegalArgumentException("private-error"));
        assertSame(input, controller.echo(input));
        final var event = aspect.onlyLog();
        assertTrue(event.requestData().contains("alice"));
        assertTrue(event.responseData().contains("alice"));
        assertFalse(event.toString().contains("private-"));
        assertFalse(event.toString().contains("stackTrace"));
        assertEquals(3, stream.available());
        assertEquals("private-token", bean.token());
    }

    @Test
    void takesTheInputSnapshotBeforeProceedingAndKeepsReturnedFailuresAsReturns() {
        final var input = new HashMap<>(Map.of("value", "before"));
        final var result = controller.modify(input);
        final var event = aspect.onlyLog();
        assertSame(input, result.data());
        assertTrue(event.requestData().contains("before"));
        assertFalse(event.requestData().contains("after"));
        assertTrue(event.responseData().contains("after"));
        assertEquals(BusinessStatus.SUCCESS, event.status());
        assertFalse(event.traceId().isBlank());
        assertNull(event.exceptionType());
    }

    @Test
    void onlyAllowsBusinessCodesAndRethrowsTheOriginalThrowable() {
        final var failure = new BizException("B_403", "private-detail");
        failure.initCause(new Exception("private-cause"));
        assertSame(failure, assertThrows(BizException.class, () -> controller.reject(failure)));
        final var event = aspect.onlyLog();
        assertEquals("B_403", event.businessCode());
        assertEquals(BizException.class.getName(), event.exceptionType());
        assertFalse(event.toString().contains("private-"));
    }

    @Test
    void dropsUntrustedCodesAndKeepsBusinessOutcomeIfSavingFails() {
        aspect.failOnSave = true;
        final var calls = new AtomicInteger();
        assertSame(calls, controller.count(calls));
        final var failure = new BizException("invalid\ncode", "private-detail");
        assertSame(failure, assertThrows(BizException.class, () -> controller.reject(failure)));
        assertEquals(1, calls.get());
        assertEquals(2, aspect.logs.size());
        assertNull(aspect.logs.getLast().businessCode());
    }

    @Test
    void hidingBothBodiesKeepsOnlyMetadataAndNoRawPath() {
        request("GET", "/users/private-id");
        assertEquals("private-value", controller.hidden("private-value"));
        final var event = aspect.onlyLog();
        assertEquals("GET", event.requestMethod());
        assertNull(event.requestData());
        assertNull(event.responseData());
        assertNull(event.requestUrl());
        assertFalse(event.toString().contains("private-"));
    }

    @Test
    void recordsOperationAndFiltersRequestAndResponseWithoutChangingResult() {
        MockHttpServletRequest request = request("POST", "/accounts");
        request.setRemoteAddr("192.0.2.1");
        request.setUserPrincipal(() -> "admin");
        Account account = new Account("alice", "private", "secret");

        assertSame(account, controller.create(account).data());

        OperationLogEvent log = aspect.onlyLog();
        assertEquals("账号", log.title());
        assertEquals(BusinessType.INSERT, log.businessType());
        assertEquals(BusinessStatus.SUCCESS, log.status());
        assertEquals(Controller.class.getName() + ".create()", log.method());
        assertEquals("POST", log.requestMethod());
        assertEquals("/accounts", log.requestUrl());
        assertEquals("192.0.2.1", log.clientIp());
        assertEquals("admin", log.operator());
        assertNotNull(log.startedAt());
        assertNotNull(log.finishedAt());
        assertTrue(log.durationMillis() >= 0);
        assertEquals(Map.of("name", "alice"), JSON.parseObject(log.requestData()));
        assertEquals(Map.of("name", "alice"), JSON.parseObject(log.responseData()).getJSONObject("data"));
    }

    @Test
    void retainsBodyWhenQueryParametersAreAlsoPresent() {
        MockHttpServletRequest request = request("POST", "/accounts");
        request.addParameter("mode", "create");
        request.addParameter("token", "secret");
        controller.create(new Account("alice", "private", "secret"));

        String params = aspect.onlyLog().requestData();
        assertTrue(params.contains("create"));
        assertTrue(params.contains("alice"));
        assertFalse(params.contains("private"));
        assertFalse(params.contains("secret"));
    }

    @Test
    void recordsFilteredQueryAndRethrowsOriginalFailure() {
        MockHttpServletRequest request = request("GET", "/" + "a".repeat(300));
        request.addParameter("ids", "1", "2");
        request.addParameter("oldPassword", "private");
        request.addParameter("token", "secret");
        IllegalStateException failure = new IllegalStateException("出错".repeat(1100));

        assertSame(failure, assertThrows(IllegalStateException.class, () -> controller.fail(failure)));

        OperationLogEvent log = aspect.onlyLog();
        assertEquals(BusinessStatus.FAIL, log.status());
        assertEquals(IllegalStateException.class.getName(), log.exceptionType());
        assertFalse(log.toString().contains("出错"));
        assertEquals(255, log.requestUrl().length());
        assertEquals(Map.of("ids", "1,2"), JSON.parseObject(log.requestData()));
        assertNull(log.responseData());
    }

    @Test
    void skipsInfrastructureFilesAndExcludedArguments() {
        MockHttpServletRequest request = request("PUT", "/accounts");
        MockMultipartFile file = new MockMultipartFile("avatar", new byte[]{1});

        controller.update("alice", "private", "secret", request, new MockHttpServletResponse(),
                file, new MockMultipartFile[]{file}, List.of("text", file), Map.of("file", file));

        OperationLogEvent log = aspect.onlyLog();
        assertEquals("\"alice\"", log.requestData());
        assertNull(log.responseData());
    }

    @Test
    void respectsDisabledRequestLoggingWithoutServletContext() {
        assertEquals("ok", controller.check("private"));

        OperationLogEvent log = aspect.onlyLog();
        assertNull(log.requestUrl());
        assertNull(log.requestData());
        assertEquals("\"ok\"", log.responseData());
    }

    @Test
    void limitsRequestAndResponseSize() {
        request("POST", "/accounts");
        controller.create(new Account("a".repeat(2100), null, null));

        OperationLogEvent log = aspect.onlyLog();
        assertEquals(2000, log.requestData().length());
        assertEquals(2000, log.responseData().length());
    }

    @Test
    void excludesFilesInsideFormObjects() {
        request("POST", "/avatars");
        MockMultipartFile file = new MockMultipartFile("avatar", new byte[]{1});
        controller.upload(new Avatar("alice", file));

        assertEquals(Map.of("name", "alice"), JSON.parseObject(aspect.onlyLog().requestData()));
    }

    @Test
    void keepsOperationWhenOneArgumentCannotBeSerialized() {
        request("POST", "/avatars");
        assertEquals("ok", controller.upload(new UnreadableForm()));

        OperationLogEvent log = aspect.onlyLog();
        assertEquals(BusinessStatus.SUCCESS, log.status());
        assertEquals("\"ok\"", log.responseData());
    }

    /**
     * 记录事件并模拟保存失败的测试切面
     *
     * <p>类型：class；源文件：LogAspectTest.java</p>
     * <p>创建时间：2026/12/26 23:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    @Aspect
    static class RecordingAspect extends LogAspect {
        final List<OperationLogEvent> logs = new ArrayList<>();
        boolean failOnSave;

        OperationLogEvent onlyLog() {
            assertEquals(1, logs.size());
            return logs.getFirst();
        }

        @Override
        protected void saveOperLog(final OperationLogEvent event) {
            logs.add(event);
            if (failOnSave) {
                throw new IllegalArgumentException("private-hook");
            }
        }
    }

    /**
     * 提供密码和自定义排除字段的测试账号
     *
     * <p>类型：record；源文件：LogAspectTest.java</p>
     * <p>创建时间：2026/12/26 23:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    record Account(String name, String password, String token) {
    }

    /**
     * 提供带上传文件的测试表单
     *
     * <p>类型：record；源文件：LogAspectTest.java</p>
     * <p>创建时间：2026/12/26 23:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    record Avatar(String name, MockMultipartFile file) {
    }

    /**
     * 模拟读取属性失败的表单
     *
     * <p>类型：class；源文件：LogAspectTest.java</p>
     * <p>创建时间：2026/12/26 23:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    public static class UnreadableForm {
        public Object getItem() {
            throw new IllegalStateException("unreadable");
        }
    }

    /**
     * 提供操作日志代理测试方法
     *
     * <p>类型：class；源文件：LogAspectTest.java</p>
     * <p>创建时间：2026/12/26 23:26</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/26
     */
    static class Controller {
        @AopLog(excludeParamNames = "token", isSaveResponseData = false)
        public String header(@RequestHeader("token") final String credential,
                             @CookieValue(name = "session") final String cookie, final String name) {
            return credential;
        }

        @AopLog(isSaveResponseData = false)
        public void hiddenFailure() {
            throw new BizRuntimeException("403", "secret-message");
        }

        @AopLog(excludeParamNames = {"id", "credential"})
        public void aliases(@PathVariable("id") final String value, @RequestParam(name = "login") final String credential) {
        }

        @AopLog(excludeParamNames = {"mobile", "token"})
        public Object echo(@RequestBody final Object body) {
            return body;
        }

        @AopLog
        public WrapperResponse<Map<String, String>> modify(final Map<String, String> input) {
            input.put("value", "after");
            return new WrapperResponse<>("400", "业务拒绝", input);
        }

        @AopLog
        public void reject(final BizException failure) throws BizException {
            throw failure;
        }

        @AopLog
        public AtomicInteger count(final AtomicInteger calls) {
            calls.incrementAndGet();
            return calls;
        }

        @AopLog(isSaveRequestData = false, isSaveResponseData = false)
        public String hidden(final String value) {
            return value;
        }

        @AopLog(title = "账号", businessType = BusinessType.INSERT, excludeParamNames = "token")
        public WrapperResponse<Account> create(@RequestBody final Account account) {
            return WrapperResponse.success(account);
        }

        @AopLog(excludeParamNames = "token")
        public void fail(final IllegalStateException failure) {
            throw failure;
        }

        @AopLog(isSaveResponseData = false, excludeParamNames = "token")
        public String update(final String name, final String newPassword, final String token,
                             final Object request, final Object response,
                             final Object file, final Object files, final List<?> list, final Map<?, ?> map) {
            return "private";
        }

        @AopLog(isSaveRequestData = false)
        public String check(final String value) {
            return "ok";
        }

        @AopLog
        public String upload(final Object value) {
            return "ok";
        }
    }
}
