package example.redis;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 启动订单缓存与分布式锁示例
 *
 * <p>类型：class；源文件：RedisExampleApplication.java</p>
 * <p>创建时间：2026/12/30 17:00</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@SpringBootApplication
public class RedisExampleApplication {

    public static void main(final String[] args) {
        SpringApplication.run(RedisExampleApplication.class, args);
    }
}
