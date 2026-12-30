package example.redis;

/**
 * 用于演示字符串、JSON 对象与 Hash 字段读写的模拟订单
 *
 * <p>类型：record；源文件：Order.java</p>
 * <p>创建时间：2026/12/30 17:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public record Order(String status, Item item, String channel) {

    /**
     * 以 JSON 形式缓存的商品明细
     *
     * <p>类型：record；源文件：Order.java</p>
     * <p>创建时间：2026/12/30 17:00</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/30
     */
    public record Item(String sku, int quantity) {
    }
}
