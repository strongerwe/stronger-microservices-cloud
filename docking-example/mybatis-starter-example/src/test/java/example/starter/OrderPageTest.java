package example.starter;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import io.stronger.mybatis.pagination.MybatisPlusPages;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import io.stronger.pagination.exception.InvalidPageRequestException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用真实工厂和 JDBC 验证默认分页、插件接管、越界与免计数取批
 *
 * <p>类型：class；源文件：OrderPageTest.java</p>
 * <p>创建时间：2027/01/02 12:01</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class OrderPageTest {

    private static final PageRequest<String> SECOND = new PageRequest<>(2L, 2, null, null, "01");
    private final SqlTrace trace = new SqlTrace();

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void secondPageHasTheSameCountAndBoundedRows(final boolean xml) {
        trace.withDatabase("orders.sql", app -> app.withUserConfiguration(MybatisStarterExample.class)
                .run(ctx -> {
                    final var result = MybatisStarterExample.query(ctx.getBean(OrderMapper.class), SECOND, 1L, xml);
                    assertThat(result.map(Order::id)).isEqualTo(new PageResult<>(2L, 2, 5L, List.of(103L, 102L)));
                    assertThat(trace.calls).hasSize(2);
                    final var count = trace.calls.getFirst();
                    final var rows = trace.calls.getLast();
                    assertThat(count.sql).contains("count(", "scope_id", "status").doesNotContain("limit");
                    assertThat(count.parameters).containsExactly(1L, "01");
                    assertThat(rows.sql).contains("scope_id", "status").containsOnlyOnce("limit")
                            .endsWith("order by id desc limit ? offset ?");
                    assertThat(rows.parameters).containsExactly(1L, "01", 2L, 2L);
                    assertThat(rows.rows).isEqualTo(2);
                }));
    }

    @Test
    void disabledWithoutHostReallyReadsAllFiveRows() {
        trace.withDatabase("orders.sql", app -> app.withUserConfiguration(MybatisStarterExample.class)
                .withPropertyValues("stronger.mybatis.enabled=false").run(ctx -> {
                    final var mapper = ctx.getBean(OrderMapper.class);
                    assertThatThrownBy(() -> MybatisStarterExample.query(mapper, SECOND, 1L, false))
                            .isInstanceOf(IllegalArgumentException.class);
                    assertThat(trace.calls).hasSize(1);
                    assertThat(trace.calls.getFirst().sql).doesNotContain("limit");
                    assertThat(trace.calls.getFirst().rows).isEqualTo(5);
                }));
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "page", "chain", "disabled"})
    void scopeIsAppliedBeforeCountingAndPaging(final String mode) {
        final var scope = new OrderScope();
        final var page = new PaginationInnerInterceptor(DbType.H2);
        page.setMaxLimit(100L);
        final var host = new MybatisPlusInterceptor();
        host.addInnerInterceptor(scope);
        host.addInnerInterceptor(page);
        trace.withDatabase("orders.sql", app -> {
            final var scoped = app.withUserConfiguration(MybatisStarterExample.class)
                    .withBean(OrderScope.class, () -> scope);
            final var configured = switch (mode) {
                case "default" -> scoped.withPropertyValues("stronger.mybatis.pagination.db-type=h2");
                case "page" -> scoped.withBean(PaginationInnerInterceptor.class, () -> page);
                case "chain", "disabled" -> scoped.withBean(MybatisPlusInterceptor.class, () -> host)
                        .withPropertyValues("stronger.mybatis.enabled=" + mode.equals("chain"));
                default -> throw new IllegalArgumentException(mode);
            };
            configured.run(ctx -> {
                final var mapper = ctx.getBean(OrderMapper.class);
                // 只传状态，让范围条件完全由宿主插件提供。
                final PageResult<Order> result = MybatisPlusPages.selectPage(SECOND, PagePolicy.byUniqueKey("id"),
                        Map.of("id", "id"), (p, status) -> mapper.selectPage(p,
                                new QueryWrapper<Order>().eq("status", status)));
                assertThat(result.total()).isEqualTo(5);
                assertThat(result.map(Order::id).items()).containsExactly(103L, 102L);
                assertThat(trace.calls).hasSize(2).allSatisfy(call ->
                        assertThat(call.sql).contains("scope_id = 1", "status = ?"));
                assertThat(trace.calls.getFirst().sql).contains("count(");
                assertThat(trace.calls.getLast().sql).containsOnlyOnce("limit");
                assertThat(trace.calls.getLast().rows).isEqualTo(2);
            });
        });
    }

    @Test
    void validatesSizeBeforeSqlAndDoesNotResetOutOfRangePages() {
        trace.withDatabase("hundred.sql", app -> app.withUserConfiguration(MybatisStarterExample.class).run(ctx -> {
            final var mapper = ctx.getBean(OrderMapper.class);
            assertThatThrownBy(() -> MybatisStarterExample.query(mapper,
                    new PageRequest<>(1L, 101, null, null, "01"), 1L, false))
                    .isInstanceOf(InvalidPageRequestException.class).hasMessageContaining("pageSize");
            assertThat(trace.calls).isEmpty();
            final var result = MybatisStarterExample.query(mapper,
                    new PageRequest<>(1L, 100, null, null, "01"), 1L, false);
            assertThat(result.items()).hasSize(100);
            assertThat(trace.calls.getLast().rows).isEqualTo(100);
        }));
        trace.calls.clear();
        trace.withDatabase("orders.sql", app -> app.withUserConfiguration(MybatisStarterExample.class).run(ctx -> {
            final var page = MybatisStarterExample.query(ctx.getBean(OrderMapper.class),
                    new PageRequest<>(4L, 2, null, null, "01"), 1L, true);
            assertThat(page).isEqualTo(new PageResult<Order>(4L, 2, 5L, List.of()));
            assertThat(trace.calls).hasSize(1);
            assertThat(trace.calls.getFirst().sql).contains("count(");
        }));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void batchQueriesStopAtEmptyPageOrFailure(final boolean fail) {
        trace.withDatabase("batches.sql", app -> app.withUserConfiguration(MybatisStarterExample.class).run(ctx -> {
            final var mapper = ctx.getBean(OrderMapper.class);
            if (fail) {
                trace.failAt(2);
                assertThatThrownBy(() -> readBatches(mapper)).hasRootCause(trace.failure);
                assertThat(trace.calls).hasSize(2);
            } else {
                assertThat(readBatches(mapper)).containsExactly(4L, 3L, 2L, 1L);
                assertThat(trace.calls).extracting(call -> call.rows).containsExactly(2, 2, 0);
                assertThat(trace.calls.getLast().parameters).containsExactly(1L, "01", 2L, 4L);
            }
            assertThat(trace.calls).allSatisfy(call ->
                    assertThat(call.sql).containsOnlyOnce("limit").doesNotContain("count("));
            assertThat(trace.closed()).isTrue();
        }));
    }

    /**
     * 模拟导出方按页推进，遇到短批或空批后结束。
     *
     * @param mapper 当前示例中的订单查询接口
     * @return 依次读出的订单编号
     */
    private static List<Long> readBatches(final OrderMapper mapper) {
        final var ids = new ArrayList<Long>();
        for (long number = 1; ; number++) {
            final List<Order> batch = MybatisPlusPages.selectBatch(new PageRequest<>(number, 2, null, null, "01"),
                    PagePolicy.byUniqueKey("id"), Map.of("id", "id"),
                    (page, status) -> mapper.pageByScope(page, 1L, status));
            batch.forEach(order -> ids.add(order.id()));
            if (batch.size() < 2) {
                return ids;
            }
        }
    }

    /**
     * 在分页前按服务端范围改写测试订单查询
     *
     * <p>类型：class；源文件：OrderPageTest.java</p>
     * <p>创建时间：2027/01/02 12:07</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @org.springframework.core.annotation.Order(10)
    static final class OrderScope extends TenantLineInnerInterceptor {
        OrderScope() {
            super(new TenantLineHandler() {
                @Override
                public Expression getTenantId() {
                    return new LongValue(1L);
                }

                @Override
                public String getTenantIdColumn() {
                    return "scope_id";
                }
            });
        }
    }
}
