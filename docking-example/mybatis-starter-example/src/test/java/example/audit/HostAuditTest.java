package example.audit;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import example.starter.SqlTrace;
import io.stronger.mybatis.autoconfigure.StrongerMybatisAutoConfiguration;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.reflection.MetaObject;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 对照官方装配与 Stronger 装配下宿主审计和逻辑删除的行为
 *
 * <p>类型：class；源文件：HostAuditTest.java</p>
 * <p>创建时间：2027/01/02 12:04</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class HostAuditTest {

    private static final Instant CREATED = Instant.parse("2027-01-01T00:00:00Z");
    private static final Instant UPDATED = CREATED.plusSeconds(60);

    @Test
    void keepsHostWriteRules() {
        final var official = exercise(false);
        assertThat(official).startsWith("insert", "update");
        assertThat(exercise(true)).isEqualTo(official);
    }

    /**
     * 两组使用相同字段映射与固定时间，分别通过 Mapper 和 JDBC 核对物理行。
     *
     * @param starter 是否加载 Stronger 自动配置
     * @return 依调用顺序记录的宿主填充操作
     */
    private static List<String> exercise(final boolean starter) {
        final var handler = new HostFill();
        new SqlTrace().withDatabase("audit.sql", app -> {
            final var configured = app.withUserConfiguration(AuditApplication.class)
                    .withBean(HostFill.class, () -> handler);
            final var target = starter ? configured : configured.withPropertyValues(
                    "spring.autoconfigure.exclude=" + StrongerMybatisAutoConfiguration.class.getName());
            target.run(ctx -> {
                assertThat(ctx.containsBean("strongerPaginationInnerInterceptor")).isEqualTo(starter);
                assertThat(ctx).hasSingleBean(MetaObjectHandler.class);
                final var mapper = ctx.getBean(AuditMapper.class);
                final var jdbc = ctx.getBean(JdbcTemplate.class);
                final var row = new AuditRow();
                row.id = 72L;
                row.title = "created";
                assertThat(mapper.insert(row)).isOne();
                final var inserted = mapper.selectById(72L);
                assertThat(inserted.createTime).isEqualTo(CREATED);
                assertThat(inserted.updateTime).isNull();
                assertThat(inserted.deleted).isFalse();
                inserted.title = "updated";
                assertThat(mapper.updateById(inserted)).isOne();
                final var updated = mapper.selectById(72L);
                assertThat(updated.id).isEqualTo(72L);
                assertThat(updated.title).isEqualTo("updated");
                assertThat(updated.createTime).isEqualTo(CREATED);
                assertThat(updated.updateTime).isEqualTo(UPDATED);
                assertThat(mapper.deleteById(72L)).isOne();
                assertThat(mapper.selectById(72L)).isNull();
                assertThat(jdbc.queryForObject("""
                        SELECT count(*) FROM demo_audit
                        WHERE id=72 AND is_delete=1 AND title='updated' AND create_time=? AND update_time=?
                        """, Integer.class, CREATED, UPDATED)).isOne();
            });
        });
        return handler.operations;
    }

    /**
     * 只加载当前测试包的宿主 Mapper 和官方配置
     *
     * <p>类型：class；源文件：HostAuditTest.java</p>
     * <p>创建时间：2027/01/02 12:04</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AuditApplication {
    }

    /**
     * 执行宿主审计实体的插入、更新与逻辑删除
     *
     * <p>类型：interface；源文件：HostAuditTest.java</p>
     * <p>创建时间：2027/01/02 12:04</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @Mapper
    interface AuditMapper extends BaseMapper<AuditRow> {
    }

    /**
     * 映射带输入主键及显式填充策略的宿主测试表
     *
     * <p>类型：class；源文件：HostAuditTest.java</p>
     * <p>创建时间：2027/01/02 12:04</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    @TableName("demo_audit")
    static class AuditRow {
        @TableId(type = IdType.INPUT)
        public Long id;
        public String title;
        @TableField(fill = FieldFill.INSERT)
        public Instant createTime;
        @TableField(fill = FieldFill.UPDATE)
        public Instant updateTime;
        @TableField("is_delete")
        @TableLogic(value = "0", delval = "1")
        public Boolean deleted;
    }

    /**
     * 记录宿主填充回调并写入可重复验证的时间
     *
     * <p>类型：class；源文件：HostAuditTest.java</p>
     * <p>创建时间：2027/01/02 12:04</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/02
     */
    static final class HostFill implements MetaObjectHandler {
        private final List<String> operations = new ArrayList<>();

        /**
         * 在插入时写入固定创建时间。
         *
         * @param metaObject 宿主提交的实体
         */
        @Override
        public void insertFill(final MetaObject metaObject) {
            operations.add("insert");
            setFieldValByName("createTime", CREATED, metaObject);
        }

        /**
         * 在更新时写入固定更新时间。
         *
         * @param metaObject 宿主提交的实体
         */
        @Override
        public void updateFill(final MetaObject metaObject) {
            operations.add("update");
            setFieldValByName("updateTime", UPDATED, metaObject);
        }
    }
}
