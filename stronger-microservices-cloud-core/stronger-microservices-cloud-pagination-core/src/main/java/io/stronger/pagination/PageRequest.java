package io.stronger.pagination;

/**
 * 分页请求，保留调用方的原始分页参数和业务条件
 *
 * <p>类型：record；源文件：PageRequest.java</p>
 * <p>创建时间：2027/01/01 00:35</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
public record PageRequest<Q>(Long pageNo, Integer pageSize, String sortBy, String direction, Q params) {
}
