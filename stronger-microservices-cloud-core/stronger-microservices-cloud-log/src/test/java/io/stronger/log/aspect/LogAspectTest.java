package io.stronger.log.aspect;

import com.alibaba.fastjson2.JSON;
import io.stronger.common.WrapperResponse;
import io.stronger.domain.system.SysOperLog;
import io.stronger.log.annotation.AopLog;
import io.stronger.log.enums.BusinessType;
import org.aspectj.lang.annotation.Aspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LogAspectTest {

    private final RecordingAspect aspect = new RecordingAspect();
    private final Controller controller = proxy();

    private Controller proxy() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new Controller());
        factory.addAspect(aspect);
        return factory.getProxy();
    }

    private MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void recordsOperationAndFiltersRequestAndResponseWithoutChangingResult() {
        MockHttpServletRequest request = request("POST", "/accounts");
        request.setRemoteAddr("192.0.2.1");
        request.setUserPrincipal(() -> "admin");
        Account account = new Account("alice", "private", "secret");

        assertSame(account, controller.create(account).data());

        SysOperLog log = aspect.onlyLog();
        assertEquals("账号", log.getTitle());
        assertEquals(1, log.getBusinessType());
        assertEquals(0, log.getStatus());
        assertEquals(Controller.class.getName() + ".create()", log.getMethod());
        assertEquals("POST", log.getRequestMethod());
        assertEquals("/accounts", log.getOperUrl());
        assertEquals("192.0.2.1", log.getOperIp());
        assertEquals("admin", log.getOperName());
        assertNotNull(log.getOperTime());
        assertNotNull(log.getCreateTime());
        assertTrue(log.getCostTime() >= 0);
        assertEquals(Map.of("name", "alice"), JSON.parseObject(log.getOperParam()));
        assertEquals(Map.of("name", "alice"), JSON.parseObject(log.getJsonResult()).getJSONObject("data"));
    }

    @Test
    void retainsBodyWhenQueryParametersAreAlsoPresent() {
        MockHttpServletRequest request = request("POST", "/accounts");
        request.addParameter("mode", "create");
        request.addParameter("token", "secret");
        controller.create(new Account("alice", "private", "secret"));

        String params = aspect.onlyLog().getOperParam();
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

        SysOperLog log = aspect.onlyLog();
        assertEquals(1, log.getStatus());
        assertEquals("出错".repeat(1000), log.getErrorMsg());
        assertEquals(255, log.getOperUrl().length());
        assertEquals(Map.of("ids", "1,2"), JSON.parseObject(log.getOperParam()));
        assertNull(log.getJsonResult());
    }

    @Test
    void skipsInfrastructureFilesAndExcludedArguments() {
        MockHttpServletRequest request = request("PUT", "/accounts");
        MockMultipartFile file = new MockMultipartFile("avatar", new byte[]{1});

        controller.update("alice", "private", "secret", request, new MockHttpServletResponse(),
                file, new MockMultipartFile[]{file}, List.of("text", file), Map.of("file", file));

        SysOperLog log = aspect.onlyLog();
        assertEquals("\"alice\"", log.getOperParam());
        assertNull(log.getJsonResult());
    }

    @Test
    void respectsDisabledRequestLoggingWithoutServletContext() {
        assertEquals("ok", controller.check("private"));

        SysOperLog log = aspect.onlyLog();
        assertNull(log.getOperUrl());
        assertNull(log.getOperParam());
        assertEquals("\"ok\"", log.getJsonResult());
    }

    @Test
    void limitsRequestAndResponseSize() {
        request("POST", "/accounts");
        controller.create(new Account("a".repeat(2100), null, null));

        SysOperLog log = aspect.onlyLog();
        assertEquals(2000, log.getOperParam().length());
        assertEquals(2000, log.getJsonResult().length());
    }

    @Test
    void excludesFilesInsideFormObjects() {
        request("POST", "/avatars");
        MockMultipartFile file = new MockMultipartFile("avatar", new byte[]{1});
        controller.upload(new Avatar("alice", file));

        assertEquals(Map.of("name", "alice"), JSON.parseObject(aspect.onlyLog().getOperParam()));
    }

    @Test
    void keepsOperationWhenOneArgumentCannotBeSerialized() {
        request("POST", "/avatars");
        assertEquals("ok", controller.upload(new UnreadableForm()));

        SysOperLog log = aspect.onlyLog();
        assertEquals(0, log.getStatus());
        assertEquals("\"ok\"", log.getJsonResult());
    }

    @Aspect
    static class RecordingAspect extends LogAspect {
        final List<SysOperLog> logs = new ArrayList<>();

        SysOperLog onlyLog() {
            assertEquals(1, logs.size());
            return logs.getFirst();
        }

        @Override
        protected void saveOperLog(SysOperLog operLog) {
            logs.add(operLog);
        }
    }

    record Account(String name, String password, String token) {
    }

    record Avatar(String name, MockMultipartFile file) {
    }

    public static class UnreadableForm {
        public Object getItem() {
            throw new IllegalStateException("unreadable");
        }
    }

    static class Controller {
        @AopLog(title = "账号", businessType = BusinessType.INSERT, excludeParamNames = "token")
        public WrapperResponse<Account> create(@RequestBody Account account) {
            return WrapperResponse.success(account);
        }

        @AopLog(excludeParamNames = "token")
        public void fail(IllegalStateException failure) {
            throw failure;
        }

        @AopLog(isSaveResponseData = false, excludeParamNames = "token")
        public String update(String name, String newPassword, String token, Object request, Object response,
                             Object file, Object files, List<?> list, Map<?, ?> map) {
            return "private";
        }

        @AopLog(isSaveRequestData = false)
        public String check(String value) {
            return "ok";
        }

        @AopLog
        public String upload(Object value) {
            return "ok";
        }
    }
}
