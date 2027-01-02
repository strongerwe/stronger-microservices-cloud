package example.starter;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.stronger.mybatis.pagination.MybatisPlusPages;
import io.stronger.pagination.PagePolicy;
import io.stronger.pagination.PageRequest;
import io.stronger.pagination.PageResult;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

import java.util.Map;

/**
 * 用默认分页插件对照标准 Mapper 与 XML 的订单查询
 *
 * <p>类型：class；源文件：MybatisStarterExample.java</p>
 * <p>创建时间：2027/01/02 11:59</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
@SpringBootConfiguration
@EnableAutoConfiguration
public class MybatisStarterExample {

    /**
     * 启动非 Web 应用，打印两种查询的总数和订单编号后释放内存库。
     *
     * @param args Spring Boot 启动参数
     */
    public static void main(final String[] args) {
        try (final var context = SpringApplication.run(MybatisStarterExample.class, args)) {
            final var mapper = context.getBean(OrderMapper.class);
            final var request = new PageRequest<>(2L, 2, null, null, "01");
            for (final boolean xml : new boolean[]{false, true}) {
                final var page = query(mapper, request, 1L, xml);
                System.out.println((xml ? "XML " : "BaseMapper ") + page.map(Order::id));
            }
        }
    }

    /**
     * 两条查询共用分页策略和服务端列映射，应用只负责业务筛选。
     *
     * @param mapper  当前应用的订单 Mapper
     * @param request 携带状态原码的分页请求
     * @param scopeId 服务端授权范围
     * @param xml     是否使用自定义 XML
     * @return 按订单号降序排列的当前页
     */
    static PageResult<Order> query(final OrderMapper mapper, final PageRequest<String> request,
                                   final long scopeId, final boolean xml) {
        return MybatisPlusPages.selectPage(request, PagePolicy.byUniqueKey("id"), Map.of("id", "id"),
                (page, status) -> xml ? mapper.pageByScope(page, scopeId, status)
                        : mapper.selectPage(page, new QueryWrapper<Order>()
                                .eq("scope_id", scopeId).eq("status", status)));
    }
}
