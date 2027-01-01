package example.mybatis;

/**
 * 订单状态与可选的导出编号上界
 *
 * <p>类型：record；源文件：OrderQuery.java</p>
 * <p>创建时间：2027/01/01 09:34</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record OrderQuery(String status, Long maxId) {
}
