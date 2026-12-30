package example.redis;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通过独立的 Spring Bean 调用加锁的缓存写入方法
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
    private final OrderCache cache;

    public OrderController(final OrderCache cache) {
        this.cache = cache;
    }

    @PutMapping("/orders/{orderId}")
    public ResponseEntity<Void> save(@PathVariable("orderId") final long orderId, @RequestBody final Order order) {
        if (order.status() == null || order.item() == null || order.channel() == null) {
            return ResponseEntity.badRequest().build();
        }
        cache.save(orderId, order);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/orders/{orderId}")
    public ResponseEntity<Order> find(@PathVariable("orderId") final long orderId) {
        return ResponseEntity.ofNullable(cache.find(orderId));
    }
}
