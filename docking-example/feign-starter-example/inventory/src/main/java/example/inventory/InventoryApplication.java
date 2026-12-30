package example.inventory;

import io.stronger.common.WrapperResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 用模拟库存区分正常响应、业务拒绝和 HTTP 失败
 *
 * <p>类型：class；源文件：InventoryApplication.java</p>
 * <p>创建时间：2026/12/30 15:08</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@SpringBootApplication
@RestController
public class InventoryApplication {
    private static final Logger LOG = LoggerFactory.getLogger(InventoryApplication.class);

    public static void main(final String[] args) {
        SpringApplication.run(InventoryApplication.class, args);
    }

    @GetMapping("/stocks/{sku}")
    public ResponseEntity<?> stock(@PathVariable("sku") final String sku) {
        LOG.info("校验库存");
        return switch (sku) {
            case "rejected" -> ResponseEntity.ok(new WrapperResponse<>("OUT_OF_STOCK", "库存不足", null));
            case "missing" -> ResponseEntity.notFound().build();
            default -> ResponseEntity.ok(WrapperResponse.success(List.of(Map.of("sku", sku, "available", 7))));
        };
    }
}
