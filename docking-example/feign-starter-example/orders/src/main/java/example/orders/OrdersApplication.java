package example.orders;

import io.stronger.common.WrapperResponse;
import io.stronger.feign.RemoteCallException;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 演示订单服务如何调用库存接口及处理已分类的失败
 *
 * <p>类型：class；源文件：OrdersApplication.java</p>
 * <p>创建时间：2026/12/30 15:08</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@SpringBootApplication
@EnableFeignClients(clients = InventoryClient.class)
@RestController
public class OrdersApplication {
    private final InventoryClient inventory;

    public OrdersApplication(final InventoryClient inventory) {
        this.inventory = inventory;
    }

    public static void main(final String[] args) {
        SpringApplication.run(OrdersApplication.class, args);
    }

    @GetMapping("/orders/{sku}")
    public WrapperResponse<List<InventoryClient.StockView>> check(@PathVariable("sku") final String sku) {
        return inventory.find(sku);
    }

    @ExceptionHandler(RemoteCallException.class)
    public ResponseEntity<String> onFailure(final RemoteCallException failure) {
        final int status = failure.getKind() == RemoteCallException.Kind.BUSINESS ? 409 : 502;
        return ResponseEntity.status(status).body(failure.getKind().name());
    }
}
