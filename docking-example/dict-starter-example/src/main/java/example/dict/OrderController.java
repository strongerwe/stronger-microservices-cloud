package example.dict;

import io.stronger.common.CommonApiError;
import io.stronger.common.WrapperResponse;
import io.stronger.dict.DictLoadException;
import io.stronger.dict.annotation.DictOutput;
import io.stronger.dict.annotation.DictTranslate;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 演示混合订单列表、按接口追加标签和业务源故障响应
 *
 * <p>类型：class；源文件：OrderController.java</p>
 * <p>创建时间：2026/12/30 20:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@RestController
public class OrderController {

    @GetMapping("/orders")
    @DictTranslate
    public WrapperResponse<List<OrderVO>> list(@RequestParam(defaultValue = "01") final String channel) {
        return WrapperResponse.success(List.of(new OrderVO("01", channel), new OrderVO("0", "02")));
    }

    @GetMapping("/orders/append")
    @DictTranslate(output = DictOutput.APPEND)
    public OrderCodes append() {
        return new OrderCodes("01", "01");
    }

    @ExceptionHandler(DictLoadException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public WrapperResponse<Void> unavailable() {
        return WrapperResponse.failure(CommonApiError.INTERNAL_ERROR);
    }
}
