package example.json;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import example.starter.SqlTrace;
import io.stronger.mybatis.json.LongListJsonTypeHandler;
import io.stronger.mybatis.json.StringListJsonTypeHandler;
import io.stronger.pagination.PageResult;
import org.apache.ibatis.session.SqlSessionFactory;
import org.assertj.core.util.Throwables;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 在自动装配的工厂中复用独立 JSON 示例并验证分页转换与批量字典查询
 *
 * <p>类型：class；源文件：StarterJsonTest.java</p>
 * <p>创建时间：2027/01/02 12:03</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class StarterJsonTest {

    private final SqlTrace trace = new SqlTrace();

    @Test
    void mapsOnlyExplicitColumnsAndSanitizesFailures() {
        trace.withDatabase("json-orders.sql", app -> app.withUserConfiguration(JsonApplication.class).run(ctx -> {
            assertThat(ctx).doesNotHaveBean(StringListJsonTypeHandler.class).doesNotHaveBean(LongListJsonTypeHandler.class);
            final var configuration = ctx.getBean(SqlSessionFactory.class).getConfiguration();
            assertThat(configuration.getTypeHandlerRegistry().hasTypeHandler(List.class)).isFalse();
            final var mapper = ctx.getBean(OrderMapper.class);
            final var row = mapper.selectById(1L);
            row.tags = List.of("01", "a,b", "01", "");
            row.reviewerIds = List.of(Long.MAX_VALUE, -1L, 7L, 7L);
            assertThat(mapper.updateById(row)).isOne();
            final var xml = mapper.find(1L, 1L);
            assertThat(xml.tags).isEqualTo(row.tags);
            assertThat(xml.reviewerIds).isEqualTo(row.reviewerIds);
            xml.tags = List.of("02");
            xml.reviewerIds = List.of(7L);
            assertThat(mapper.replaceLists(xml)).isOne();
            final var result = mapper.selectById(1L);
            assertThat(result.tags).containsExactly("02");
            assertThat(result.reviewerIds).containsExactly(7L);
            assertThat(result.note).isEqualTo("[7]");
            assertThat(result.hostTags).isEqualTo("internal");

            ctx.getBean(JdbcTemplate.class).update("UPDATE demo_order SET reviewer_ids=? WHERE id=1", "[7,\"PRIVATE_MARK\"]");
            final var failure = assertThrows(RuntimeException.class, () -> mapper.find(1L, 1L));
            assertThat(Throwables.getStackTrace(failure)).contains("reviewer_ids", "List<Long>", "下标 1")
                    .doesNotContain("PRIVATE_MARK");
        }));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void convertsAndTranslatesThePageWithThreeStatements(final boolean xml) {
        trace.withDatabase("json-orders.sql", app -> app.withUserConfiguration(JsonApplication.class).run(ctx -> {
            final PageResult<OrderResponse> result;
            try (final var session = ctx.getBean(SqlSessionFactory.class).openSession()) {
                result = MybatisJsonExample.page(session.getMapper(OrderMapper.class), 1L, xml);
            }
            assertThat(trace.calls).hasSize(3);
            assertThat(trace.calls.getFirst().sql).contains("count(", "scope_id");
            assertThat(trace.calls.get(1).sql).containsOnlyOnce("limit");
            assertThat(trace.calls.get(1).rows).isEqualTo(100);
            final var labels = trace.calls.getLast();
            assertThat(labels.sql).contains("demo_status", "scope_id");
            assertThat(labels.parameters.getFirst()).isEqualTo(1L);
            assertThat(labels.parameters.subList(1, labels.parameters.size()))
                    .containsExactlyInAnyOrder("01", "02", "03", "04", "05");
            assertThat(labels.rows).isEqualTo(5);
            assertThat(result.total()).isEqualTo(100L);
            assertThat(result.items()).hasSize(100);
            assertThat(result.items().getFirst()).isEqualTo(new OrderResponse(100L, "05", "已取消",
                    List.of("01", "a,b", "01", ""), List.of(100L, 7L)));
            final var json = new ObjectMapper();
            final var once = json.writeValueAsString(result);
            assertThat(json.writeValueAsString(result)).isEqualTo(once);
            assertThat(trace.calls).hasSize(3);
        }));
    }

    /**
     * 仅扫描原有 JSON 订单 Mapper 并加载 Spring Boot 自动配置
     *
     * <p>类型：class；源文件：StarterJsonTest.java</p>
     * <p>创建时间：2027/01/02 12:03</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = OrderMapper.class, markerInterface = BaseMapper.class)
    static class JsonApplication {
    }
}
