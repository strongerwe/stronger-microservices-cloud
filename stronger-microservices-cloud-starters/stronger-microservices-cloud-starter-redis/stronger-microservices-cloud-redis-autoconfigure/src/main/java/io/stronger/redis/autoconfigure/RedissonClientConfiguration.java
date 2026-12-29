package io.stronger.redis.autoconfigure;

import org.redisson.api.NameMapper;
import org.redisson.config.BaseConfig;
import org.redisson.config.Config;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 将 Spring Boot Redis 连接配置转换为 Redisson 客户端配置
 *
 * <p>类型：class；源文件：RedissonClientConfiguration.java</p>
 * <p>创建时间：2026/12/27 21:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
final class RedissonClientConfiguration {

    private RedissonClientConfiguration() {
    }

    static Config create(final RedisConnectionDetails connection, final RedisProperties redis,
                         final StrongerRedisProperties properties) {
        Config config = new Config().setLazyInitialization(true);
        BaseConfig<?> server;
        SslBundle ssl;
        var sentinel = connection.getSentinel();
        var cluster = connection.getCluster();
        if (sentinel != null) {
            ssl = sentinel.getSslBundle();
            server = config.useSentinelServers()
                    .setMasterName(sentinel.getMaster())
                    .setDatabase(sentinel.getDatabase())
                    .setSentinelUsername(sentinel.getUsername())
                    .setSentinelPassword(sentinel.getPassword())
                    .addSentinelAddress(addresses(sentinel.getNodes(), ssl != null));
        } else if (cluster != null) {
            ssl = cluster.getSslBundle();
            server = config.useClusterServers()
                    .addNodeAddress(addresses(cluster.getNodes(), ssl != null));
        } else {
            var standalone = connection.getStandalone();
            ssl = standalone.getSslBundle();
            boolean secure = ssl != null || StringUtils.startsWithIgnoreCase(redis.getUrl(), "rediss://");
            server = config.useSingleServer()
                    .setDatabase(standalone.getDatabase())
                    .setAddress(address(standalone.getHost(), standalone.getPort(), secure));
        }
        server.setUsername(connection.getUsername()).setPassword(connection.getPassword());
        if (redis.getConnectTimeout() != null) {
            server.setConnectTimeout(Math.toIntExact(redis.getConnectTimeout().toMillis()));
        }
        if (redis.getTimeout() != null) {
            server.setTimeout(Math.toIntExact(redis.getTimeout().toMillis()));
        }
        if (ssl != null) {
            server.setSslCiphers(ssl.getOptions().getCiphers());
            server.setSslProtocols(ssl.getOptions().getEnabledProtocols());
            server.setSslTrustManagerFactory(ssl.getManagers().getTrustManagerFactory());
            server.setSslKeyManagerFactory(ssl.getManagers().getKeyManagerFactory());
        }
        if (!properties.keyPrefix().isEmpty()) {
            server.setNameMapper(new LockNameMapper(properties));
        }
        return config;
    }

    private static String[] addresses(final List<RedisConnectionDetails.Node> nodes, final boolean secure) {
        return nodes.stream().map(node -> address(node.host(), node.port(), secure)).toArray(String[]::new);
    }

    private static String address(final String host, final int port, final boolean secure) {
        String hostname = host.contains(":") && !host.startsWith("[") ? "[" + host + "]" : host;
        return (secure ? "rediss://" : "redis://") + hostname + ":" + port;
    }

    /**
     * 使默认分布式锁与缓存使用同一键前缀
     *
     * <p>类型：record；源文件：RedissonClientConfiguration.java</p>
     * <p>创建时间：2026/12/27 21:05</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/27
     */
    private record LockNameMapper(StrongerRedisProperties properties) implements NameMapper {

        @Override
        public String map(final String name) {
            return properties.prefix(name);
        }

        @Override
        public String unmap(final String name) {
            return properties.unprefix(name);
        }
    }
}
