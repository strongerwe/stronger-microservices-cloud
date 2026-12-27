package io.stronger.domain.base;


import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;

import java.io.Serial;
import java.io.Serializable;
import java.time.Instant;

/**
 * Entity基础类
 *
 * <p>类型：class；源文件：BaseEntity.java</p>
 * <p>创建时间：2026/12/26 23:10</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/26
 */
public class BaseEntity implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键Id
     */
    @TableId(value = "id", type = IdType.INPUT)
    private Long id;

    /**
     * 创建时间
     */
    @TableField("create_time")
    private Instant createTime;

    /**
     * 更新时间
     */
    @TableField("update_time")
    private Instant updateTime;

    /**
     * 删除
     */
    @TableField("is_delete")
    @TableLogic(value = "0", delval = "1")
    private Boolean delete;

    public Instant getUpdateTime() {
        return updateTime;
    }

    public Long getId() {
        return id;
    }

    public Instant getCreateTime() {
        return createTime;
    }

    public Boolean getDelete() {
        return delete;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public void setCreateTime(Instant createTime) {
        this.createTime = createTime;
    }

    public void setUpdateTime(Instant updateTime) {
        this.updateTime = updateTime;
    }

    public void setDelete(Boolean delete) {
        this.delete = delete;
    }

    public BaseEntity() {

    }

    public BaseEntity(Long id, Instant createTime, Instant updateTime, Boolean delete) {
        this.id = id;
        this.createTime = createTime;
        this.updateTime = updateTime;
        this.delete = delete;
    }

}
