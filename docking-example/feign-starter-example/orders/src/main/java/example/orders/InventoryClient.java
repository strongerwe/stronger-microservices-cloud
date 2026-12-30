package example.orders;

import io.stronger.common.WrapperResponse;
import io.stronger.feign.autoconfigure.StrongerFeignClientConfiguration;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * 仅对固定的库存服务启用调用增强
 *
 * <p>类型：interface；源文件：InventoryClient.java</p>
 * <p>创建时间：2026/12/30 15:08</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@FeignClient(name = "inventory", contextId = "stockRead", url = "${inventory.url}",
        configuration = StrongerFeignClientConfiguration.class)
public interface InventoryClient {
    @GetMapping("/stocks/{sku}")
    WrapperResponse<List<StockView>> find(@PathVariable("sku") final String sku);

    /**
     * 库存客户端反序列化的库存明细
     *
     * <p>类型：record；源文件：InventoryClient.java</p>
     * <p>创建时间：2026/12/30 15:08</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    record StockView(String sku, int available) {
    }
}
