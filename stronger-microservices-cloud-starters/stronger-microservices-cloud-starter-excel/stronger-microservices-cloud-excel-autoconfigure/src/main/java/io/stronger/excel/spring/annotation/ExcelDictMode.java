package io.stronger.excel.spring.annotation;

/**
 * 指定字典列披露的内容和反查方式
 *
 * <p>类型：enum；源文件：ExcelDictMode.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public enum ExcelDictMode {
    /** 下拉会向文件接收人披露全部候选。 */
    CHOICE,
    /** 仅显示标签，导入要求唯一命中。 */
    LABEL,
    /** 原码和名称各占一列，导入以原码为准。 */
    PAIR
}
