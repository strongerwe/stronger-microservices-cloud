package example.context;

import io.stronger.context.StrongerContext;
import io.stronger.context.StrongerContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 展示请求跟踪号和嵌套调用结束后的上下文恢复
 *
 * <p>类型：class；源文件：TraceController.java</p>
 * <p>创建时间：2026/12/30 17:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@RestController
public class TraceController {
    private static final Logger LOG = LoggerFactory.getLogger(TraceController.class);

    @GetMapping("/trace")
    public String trace() {
        LOG.info("读取请求跟踪号");
        return StrongerContextHolder.getTraceId();
    }

    @GetMapping("/trace/nested")
    public Map<String, String> nested() {
        final String before = StrongerContextHolder.getTraceId();
        final String inner = StrongerContextHolder.callWith(new StrongerContext("order-42"), () -> {
            LOG.info("校验订单");
            return StrongerContextHolder.getTraceId();
        });
        LOG.info("回到请求作用域");
        return Map.of("before", before, "inner", inner, "after", StrongerContextHolder.getTraceId());
    }
}
