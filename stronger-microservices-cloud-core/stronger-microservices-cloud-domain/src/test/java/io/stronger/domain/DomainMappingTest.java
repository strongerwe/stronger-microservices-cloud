package io.stronger.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import io.stronger.domain.base.BaseEntity;
import io.stronger.domain.system.SysOperLog;
import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 验证实体映射注解可在没有 Spring 和数据库驱动的类路径中读取
 *
 * <p>类型：class；源文件：DomainMappingTest.java</p>
 * <p>创建时间：2027/01/02 12:06</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
class DomainMappingTest {

    @Test
    void readsInheritedMappingWithoutBoot() throws ReflectiveOperationException {
        final var log = new SysOperLog();
        final var base = log.getClass().getSuperclass();
        assertEquals(BaseEntity.class, base);
        assertEquals("sys_oper_log", log.getClass().getAnnotation(TableName.class).value());
        assertEquals(IdType.INPUT, base.getDeclaredField("id").getAnnotation(TableId.class).type());
        final var created = base.getDeclaredField("createTime").getAnnotation(TableField.class);
        assertEquals("create_time", created.value());
        assertEquals(JdbcType.UNDEFINED, created.jdbcType());
        assertEquals("update_time", base.getDeclaredField("updateTime").getAnnotation(TableField.class).value());
        final var deleted = base.getDeclaredField("delete");
        assertEquals("is_delete", deleted.getAnnotation(TableField.class).value());
        assertEquals("1", deleted.getAnnotation(TableLogic.class).delval());
        for (final var ignored : new String[]{"params", "businessTypes"}) {
            assertFalse(log.getClass().getDeclaredField(ignored).getAnnotation(TableField.class).exist());
        }
        assertThrows(ClassNotFoundException.class, () -> Class.forName("org.springframework.boot.SpringApplication"));
    }
}
