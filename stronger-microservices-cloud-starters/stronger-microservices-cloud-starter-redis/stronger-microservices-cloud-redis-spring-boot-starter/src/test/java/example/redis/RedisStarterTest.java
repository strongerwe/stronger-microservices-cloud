package example.redis;

import io.stronger.redis.StrongerRedisService;
import io.stronger.redis.annotation.RedissonLock;
import io.stronger.redis.aspect.RedissonLockAspect;
import io.stronger.redis.serializer.FastJson2JsonRedisSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.client.RedisException;
import org.redisson.config.Config;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Redis Starter 外部应用自动装配与读写测试
 *
 * <p>类型：class；源文件：RedisStarterTest.java</p>
 * <p>创建时间：2026/12/27 21:03</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/27
 */
class RedisStarterTest {

    /**
     * 提供消费应用自定义的缓存模板
     *
     * <p>类型：class；源文件：RedisStarterTest.java</p>
     * <p>创建时间：2026/12/29 22:53</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/29
     */
    @Configuration(proxyBeanMethods = false)
    static class TemplateOverrides {
        private final RedisTemplate<String, Object> objects = new RedisTemplate<>();
        private final StringRedisTemplate strings = new StringRedisTemplate();

        @Bean
        RedisTemplate<String, Object> strongerRedisTemplate(final RedisConnectionFactory factory) {
            objects.setConnectionFactory(factory);
            return objects;
        }

        @Bean
        StringRedisTemplate strongerStringRedisTemplate(final RedisConnectionFactory factory) {
            strings.setConnectionFactory(factory);
            return strings;
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Application.class)
            .withPropertyValues("spring.data.redis.repositories.enabled=false");

    @Test
    void discoversStarterWithoutScanningOrConnectingToRedis() {
        runner.withPropertyValues("spring.data.redis.port=1")
                .withBean(LockedOperation.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(StrongerRedisService.class)
                            .hasSingleBean(RedisConnectionFactory.class)
                            .hasSingleBean(RedissonClient.class)
                            .hasSingleBean(RedissonLockAspect.class);
                    assertThat(context.getBean(StrongerRedisService.class)).isExactlyInstanceOf(StrongerRedisService.class);
                    assertThat(context.getBean(RedissonLockAspect.class)).isExactlyInstanceOf(RedissonLockAspect.class);
                    assertThat(AopUtils.isAopProxy(context.getBean(LockedOperation.class))).isTrue();
                    RedisTemplate<?, ?> template = context.getBean("strongerRedisTemplate", RedisTemplate.class);
                    assertThat(template.getValueSerializer()).isInstanceOf(FastJson2JsonRedisSerializer.class);
                    assertThat(template.getHashValueSerializer()).isSameAs(template.getValueSerializer());
                    assertThat(template.getKeySerializer().deserialize("old:key".getBytes())).isEqualTo("old:key");
                    assertThat(context.getBean("redisTemplate")).isNotSameAs(template);
                    assertThat(context.getBean(StringRedisTemplate.class)).isSameAs(context.getBean("stringRedisTemplate"));
                    assertThat(context.getBean("strongerStringRedisTemplate")).isNotSameAs(context.getBean("stringRedisTemplate"));
                });
    }

    @Test
    void switchesOnlyControlFrameworkDefaults() {
        runner.withPropertyValues("stronger.redis.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(StrongerRedisService.class)
                    .doesNotHaveBean("strongerRedisTemplate").doesNotHaveBean(RedissonClient.class)
                    .doesNotHaveBean(RedissonLockAspect.class).hasBean("stringRedisTemplate");
        });
        runner.withPropertyValues("stronger.redis.lock-enabled=false").run(context ->
                assertThat(context).hasSingleBean(StrongerRedisService.class)
                        .doesNotHaveBean(RedissonClient.class).doesNotHaveBean(RedissonLockAspect.class));
        runner.withPropertyValues("spring.aop.auto=false").run(context ->
                assertThat(context).hasSingleBean(StrongerRedisService.class)
                        .doesNotHaveBean(RedissonClient.class).doesNotHaveBean(RedissonLockAspect.class));
    }

    @Test
    void cacheStillWorksWithoutRedisson() {
        runner.withClassLoader(new FilteredClassLoader("org.redisson")).run(context ->
                assertThat(context).hasSingleBean(StrongerRedisService.class).doesNotHaveBean(RedissonLockAspect.class));
    }

    @Test
    void backsOffForApplicationBeans() {
        StringRedisSerializer custom = new StringRedisSerializer();
        StrongerRedisService service = new StrongerRedisService(new RedisTemplate<>(), new StringRedisTemplate());
        RedissonLockAspect aspect = new RedissonLockAspect(null);
        runner.withBean("strongerRedisValueSerializer", RedisSerializer.class, () -> custom)
                .withBean(StrongerRedisService.class, () -> service)
                .withBean(RedissonLockAspect.class, () -> aspect)
                .run(context -> {
                    assertThat(context.getBean(StrongerRedisService.class)).isSameAs(service);
                    assertThat(context.getBean(RedissonLockAspect.class)).isSameAs(aspect);
                    RedisTemplate<?, ?> template = context.getBean("strongerRedisTemplate", RedisTemplate.class);
                    assertThat(template.getValueSerializer()).isSameAs(custom);
                    assertThat(template.getHashValueSerializer()).isSameAs(custom);
                });
    }

    @Test
    void preservesApplicationTemplatesAndKeySerializer() {
        final var keys = new StringRedisSerializer();
        runner.withBean("strongerRedisKeySerializer", RedisSerializer.class, () -> keys)
                .run(context -> {
                    assertThat(context.getBean("strongerRedisTemplate", RedisTemplate.class).getKeySerializer())
                            .isSameAs(keys);
                    assertThat(context.getBean("strongerStringRedisTemplate", StringRedisTemplate.class).getKeySerializer())
                            .isSameAs(keys);
                });
        runner.withUserConfiguration(TemplateOverrides.class).run(context -> {
            final var overrides = context.getBean(TemplateOverrides.class);
            assertThat(context.getBean("strongerRedisTemplate")).isSameAs(overrides.objects);
            assertThat(context.getBean("strongerStringRedisTemplate")).isSameAs(overrides.strings);
            assertThat(context).hasSingleBean(StrongerRedisService.class);
        });
    }

    @Test
    void validatesTtlBeforeAccessingTemplates() {
        final var service = new StrongerRedisService(null, null);
        assertThatThrownBy(() -> service.set("k", "v", null, TimeUnit.SECONDS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.set("k", "v", 0L, TimeUnit.SECONDS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setCacheObject("k", 1, Long.MAX_VALUE, TimeUnit.DAYS))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setCacheObject("k", 1, 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setJson("k", "v", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setJson("k", "v", Duration.ofNanos(999_999)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.expire("k", -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void leavesShutdownOfAnApplicationClientToItsOwner() {
        final var closes = new AtomicInteger();
        final RedissonClient client = (RedissonClient) java.lang.reflect.Proxy.newProxyInstance(
                RedissonClient.class.getClassLoader(), new Class<?>[]{RedissonClient.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "shutdown" -> { closes.incrementAndGet(); yield null; }
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "applicationClient";
                    default -> throw new AssertionError(method);
                });
        runner.withBean("applicationClient", RedissonClient.class, () -> client,
                        definition -> definition.setDestroyMethodName("shutdown"))
                .run(context -> {
                    assertThat(context.getBean(RedissonClient.class)).isSameAs(client);
                    assertThat(context).doesNotHaveBean("strongerRedissonClient");
                    assertThat(closes).hasValue(0);
                });
        assertThat(closes).hasValue(1);
    }

    @Test
    void usesTheApplicationsClientAndKeepsItWhenLockIsDisabled() {
        Config config = new Config().setLazyInitialization(true);
        config.useSingleServer().setAddress("redis://127.0.0.1:1");
        var application = runner.withBean("applicationClient", RedissonClient.class, () -> Redisson.create(config),
                definition -> definition.setDestroyMethodName("shutdown"));
        application.run(context -> {
            assertThat(context).hasSingleBean(RedissonClient.class).hasSingleBean(RedissonLockAspect.class)
                    .doesNotHaveBean("strongerRedissonClient");
        });
        application.withPropertyValues("stronger.redis.lock-enabled=false").run(context ->
                assertThat(context).hasBean("applicationClient").doesNotHaveBean(RedissonLockAspect.class));
    }

    @Test
    void mapsBootConnectionSettingsToLazyRedissonClient() {
        AtomicReference<RedissonClient> client = new AtomicReference<>();
        runner.withPropertyValues("spring.data.redis.url=rediss://app:example@127.0.0.1:6380/7",
                        "spring.data.redis.connect-timeout=2s", "spring.data.redis.timeout=750ms",
                        "stronger.redis.key-prefix=shop:")
                .run(context -> {
                    client.set(context.getBean(RedissonClient.class));
                    Config config = client.get().getConfig();
                    assertThat(config.isLazyInitialization()).isTrue();
                    var server = config.useSingleServer();
                    assertThat(server.getAddress()).isEqualTo("rediss://127.0.0.1:6380");
                    assertThat(server.getUsername()).isEqualTo("app");
                    assertThat(server.getPassword()).isEqualTo("example");
                    assertThat(server.getDatabase()).isEqualTo(7);
                    assertThat(server.getConnectTimeout()).isEqualTo(2000);
                    assertThat(server.getTimeout()).isEqualTo(750);
                    assertThat(server.getNameMapper().map("lock")).isEqualTo("shop:lock");
                    assertThat(server.getNameMapper().unmap("shop:lock")).isEqualTo("lock");
                });
        assertThat(client.get().isShutdown()).isTrue();
    }

    @Test
    void usesSentinelOrClusterNodesInsteadOfTheDefaultStandaloneHost() {
        runner.withPropertyValues("spring.data.redis.sentinel.master=orders",
                        "spring.data.redis.sentinel.nodes=127.0.0.1:26379,127.0.0.1:26380",
                        "spring.data.redis.sentinel.password=sentinel", "spring.data.redis.database=6")
                .run(context -> {
                    var server = context.getBean(RedissonClient.class).getConfig().useSentinelServers();
                    assertThat(server.getMasterName()).isEqualTo("orders");
                    assertThat(server.getDatabase()).isEqualTo(6);
                    assertThat(server.getSentinelPassword()).isEqualTo("sentinel");
                    assertThat(server.getSentinelAddresses()).containsExactly("redis://127.0.0.1:26379", "redis://127.0.0.1:26380");
                });
        runner.withPropertyValues("spring.data.redis.cluster.nodes=127.0.0.1:7000,127.0.0.1:7001",
                        "spring.data.redis.ssl.enabled=true")
                .run(context -> {
                    var server = context.getBean(RedissonClient.class).getConfig().useClusterServers();
                    assertThat(server.getNodeAddresses()).containsExactly("rediss://127.0.0.1:7000", "rediss://127.0.0.1:7001");
                });
    }

    @Test
    @EnabledIfSystemProperty(named = "stronger.redis.test.port", matches = "[0-9]+")
    void readsLegacyValuesAndAppliesTheSamePrefixToCacheAndLock() {
        String prefix = "demo:" + UUID.randomUUID() + ":";
        runner.withPropertyValues("spring.data.redis.host=127.0.0.1",
                        "spring.data.redis.port=" + System.getProperty("stronger.redis.test.port"),
                        "spring.data.redis.database=3", "stronger.redis.key-prefix=" + prefix)
                .withBean(LockedOperation.class)
                .run(context -> {
                    StrongerRedisService service = context.getBean(StrongerRedisService.class);
                    StringRedisTemplate raw = context.getBean("stringRedisTemplate", StringRedisTemplate.class);
                    String lockKey = prefix + "order:42";
                    try {
                        raw.opsForValue().set(prefix + "legacy", "{\"id\":42}");
                        Map<?, ?> legacy = service.getJson("legacy", Map.class);
                        assertThat(legacy.get("id")).isEqualTo(42);
                        service.set("text", "中文");
                        assertThat(service.get("text")).isEqualTo("中文");
                        service.set("text", "123", 60L, TimeUnit.SECONDS);
                        assertThat(raw.opsForValue().get(prefix + "text")).isEqualTo("123");
                        assertThat(service.getExpire("text")).isPositive();
                        service.setJson("number", 42, Duration.ofMinutes(1));
                        assertThat(service.getJson("number", Integer.class)).isEqualTo(42);
                        service.setHash("profile", "name", "Jane");
                        assertThat(service.<String>getHash("profile", "name")).isEqualTo("Jane");
                        assertThat(raw.opsForHash().hasKey(prefix + "profile", "name")).isTrue();
                        LockedOperation operation = context.getBean(LockedOperation.class);
                        assertThat(operation.execute("42", () -> Boolean.TRUE.equals(raw.hasKey(lockKey)))).isTrue();
                        assertThat(raw.hasKey(lockKey)).isFalse();
                    } finally {
                        raw.delete(List.of(prefix + "legacy", prefix + "text", prefix + "number", prefix + "profile", lockKey));
                    }
                });
    }

    @Test
    @EnabledIfSystemProperty(named = "stronger.redis.test.port", matches = "[0-9]+")
    void connectionFailureIsPropagatedWithoutRunningUnlockedBusinessCode() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        runner.withPropertyValues("spring.data.redis.host=127.0.0.1", "spring.data.redis.port=" + port,
                        "spring.data.redis.connect-timeout=200ms", "spring.data.redis.timeout=500ms")
                .withBean(LockedOperation.class)
                .run(context -> {
                    StrongerRedisService service = context.getBean(StrongerRedisService.class);
                    assertThatThrownBy(() -> service.get("missing")).isInstanceOf(RedisConnectionFailureException.class);
                    LockedOperation operation = context.getBean(LockedOperation.class);
                    assertThatThrownBy(() -> operation.execute("42", () -> {
                        throw new AssertionError("未取得分布式锁时禁止执行业务逻辑");
                    })).isInstanceOf(RedisException.class);
                });
    }

    /**
     * 仅启用 Spring Boot 自动配置的消费端
     *
     * <p>类型：class；源文件：RedisStarterTest.java</p>
     * <p>创建时间：2026/12/27 21:03</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/27
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Application {
    }

    /**
     * 在受保护方法内检查实际锁键的业务探针
     *
     * <p>类型：class；源文件：RedisStarterTest.java</p>
     * <p>创建时间：2026/12/27 21:03</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/27
     */
    static class LockedOperation {

        @RedissonLock(keyTemplate = "order:{}", suffix = "#p0")
        public boolean execute(final String id, final BooleanSupplier action) {
            return action.getAsBoolean();
        }
    }
}
