package io.stronger.excel.spring.exception;

/**
 * 标识模型声明错误，只报告模型、字段及声明约束
 *
 * <p>类型：class；源文件：ExcelMappingException.java</p>
 * <p>创建时间：2026/12/31 22:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelMappingException extends IllegalArgumentException {

    /**
     * 根据模型及可选的字段名构造映射错误提示。
     *
     * @param model  声明不合法的模型类
     * @param field  出错的字段名，模型级错误传入 {@code null}
     * @param reason 违反的映射约束，不包含行数据
     */
    public ExcelMappingException(final Class<?> model, final String field, final String reason) {
        super(model.getName() + (field == null ? "" : "." + field) + " " + reason);
    }
}
