package example.log;

import io.stronger.log.annotation.AopLog;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 演示从嵌套请求对象和 Map 的调用日志中过滤敏感字段
 *
 * <p>类型：class；源文件：OrderController.java</p>
 * <p>创建时间：2026/12/30 17:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@RestController
public class OrderController {

    @AopLog(title = "提交订单", excludeParamNames = {"token", "mobile"})
    @PostMapping("/orders")
    public SubmitOrderResponse submit(@RequestBody final SubmitOrderRequest request) {
        return new SubmitOrderResponse(request.orderId(), "accepted");
    }

    @AopLog(title = "提交订单", excludeParamNames = {"token", "mobile"})
    @PostMapping("/orders/map")
    public SubmitOrderResponse submitMap(@RequestBody final Map<String, String> order) {
        return new SubmitOrderResponse(order.get("orderId"), "accepted");
    }

    /**
     * 包含令牌和收件信息的模拟订单请求
     *
     * <p>类型：record；源文件：OrderController.java</p>
     * <p>创建时间：2026/12/30 17:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public record SubmitOrderRequest(String orderId, String token, ReceiverDTO receiver) {
    }

    /**
     * 展示嵌套字段过滤的收件信息
     *
     * <p>类型：record；源文件：OrderController.java</p>
     * <p>创建时间：2026/12/30 17:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public record ReceiverDTO(String city, String mobile) {
    }

    /**
     * 返回订单编号与受理状态
     *
     * <p>类型：record；源文件：OrderController.java</p>
     * <p>创建时间：2026/12/30 17:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public record SubmitOrderResponse(String orderId, String state) {
    }
}
