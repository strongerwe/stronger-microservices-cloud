package io.stronger.mybatis.autoconfigure;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.beans.factory.ListableBeanFactory;

/**
 * 校验实际会话工厂的分页插件、内插件顺序及分页边界
 *
 * <p>类型：class；源文件：PaginationValidator.java</p>
 * <p>创建时间：2027/01/02 11:54</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
final class PaginationValidator {

    static final long MAX_LIMIT = 100L;

    private PaginationValidator() {
    }

    /**
     * 检查工厂最终安装的插件链，不修改宿主实例或顺序。
     *
     * @param beans 提供官方会话工厂及宿主声明的内插件
     * @throws IllegalStateException 插件链缺失、重复、遗漏内插件或分页参数冲突
     */
    static void validate(final ListableBeanFactory beans) {
        final var factory = beans.getBean(SqlSessionFactory.class);
        final var chains = factory.getConfiguration().getInterceptors().stream()
                .filter(MybatisPlusInterceptor.class::isInstance)
                .map(MybatisPlusInterceptor.class::cast).toList();
        if (chains.size() != 1) {
            throw conflict("应安装一个 MybatisPlusInterceptor，实际为 " + chains.size());
        }
        final var plugins = chains.getFirst().getInterceptors();
        final var pages = plugins.stream().filter(PaginationInnerInterceptor.class::isInstance)
                .map(PaginationInnerInterceptor.class::cast).toList();
        if (pages.size() != 1) {
            throw conflict("应安装一个 PaginationInnerInterceptor，实际为 " + pages.size());
        }
        final var page = pages.getFirst();
        if (plugins.getLast() != page) {
            throw conflict("请将分页插件放在内插件链末尾，并为范围改写插件指定更早的顺序");
        }
        if (!Long.valueOf(MAX_LIMIT).equals(page.getMaxLimit()) || page.isOverflow()) {
            throw conflict("分页插件必须设置 maxLimit=100、overflow=false");
        }
        // 完整链可包含自行构造的插件，独立声明的 Bean 则必须按原实例装入。
        beans.getBeansOfType(InnerInterceptor.class).forEach((name, bean) -> {
            if (plugins.stream().noneMatch(plugin -> plugin == bean)) {
                throw conflict("未装入内插件 " + name + "，请将该实例加入宿主链或移除多余声明");
            }
        });
    }

    private static IllegalStateException conflict(final String reason) {
        return new IllegalStateException("SqlSessionFactory [sqlSessionFactory] 分页配置冲突，" + reason
                + "。请修正插件链或设置 stronger.mybatis.enabled=false 后自行管理分页");
    }
}
