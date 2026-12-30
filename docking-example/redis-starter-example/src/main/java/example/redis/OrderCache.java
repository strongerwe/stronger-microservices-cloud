package example.redis;

import io.stronger.redis.StrongerRedisService;
import io.stronger.redis.annotation.RedissonLock;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 按订单号串行写入缓存并读取三种格式的订单数据
 *
 * <p>类型：class；源文件：OrderCache.java</p>
 * <p>创建时间：2026/12/30 17:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@Service
public class OrderCache {
    private static final Duration TTL = Duration.ofMinutes(5);
    private final StrongerRedisService redis;

    public OrderCache(final StrongerRedisService redis) {
        this.redis = redis;
    }

    @RedissonLock(keyTemplate = "lock:order:{}", suffix = "#p0")
    public void save(final long orderId, final Order order) {
        final String key = "order:" + orderId;
        redis.set(key + ":status", order.status(), TTL.toSeconds(), TimeUnit.SECONDS);
        redis.setJson(key + ":item", order.item(), TTL);
        redis.setHash(key + ":meta", "channel", order.channel());
        redis.expire(key + ":meta", TTL.toSeconds());
    }

    public Order find(final long orderId) {
        final String key = "order:" + orderId;
        final String status = redis.get(key + ":status");
        final Order.Item item = redis.getJson(key + ":item", Order.Item.class);
        final String channel = redis.getHash(key + ":meta", "channel", String.class);
        return status == null || item == null || channel == null ? null : new Order(status, item, channel);
    }
}
