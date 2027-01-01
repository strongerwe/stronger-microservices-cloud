package example.order.api;

/**
 * 仅修改备注，缺省或为 null 时保留原值
 *
 * <p>类型：record；源文件：OrderPatchRequest.java</p>
 * <p>创建时间：2027/01/01 10:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record OrderPatchRequest(String note) {
}
