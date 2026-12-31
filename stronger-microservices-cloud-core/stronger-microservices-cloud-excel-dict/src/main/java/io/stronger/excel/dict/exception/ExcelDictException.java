package io.stronger.excel.dict.exception;

/**
 * 标识接触工作簿和业务数据前的字典准备故障
 *
 * <p>类型：class；源文件：ExcelDictException.java</p>
 * <p>创建时间：2026/12/31 17:44</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
public final class ExcelDictException extends RuntimeException {

    private final Reason reason;

    public ExcelDictException(final Reason reason) {
        this(reason, null);
    }

    public ExcelDictException(final Reason reason, final Throwable cause) {
        super("Excel 字典准备失败，原因 " + reason, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    /**
     * 区分配置、加载、候选完整性、容量与列模式冲突
     *
     * <p>类型：enum；源文件：ExcelDictException.java</p>
     * <p>创建时间：2026/12/31 17:44</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2026/12/31
     */
    public enum Reason {
        MISSING_PROVIDER, LOAD_FAILED, INVALID_RESPONSE, MISSING_TYPE, EXTRA_TYPE,
        INVALID_OPTION, DUPLICATE_CODE, TYPE_LIMIT, TOTAL_LIMIT,
        EMPTY_CHOICE, CHOICE_COLLISION, AMBIGUOUS_LABEL
    }
}
