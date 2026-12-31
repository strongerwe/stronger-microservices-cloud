package io.stronger.dict.web;

import io.stronger.common.CommonApiError;
import io.stronger.common.WrapperResponse;

/**
 * 隔离可选的 common 依赖并只展开一层成功响应
 *
 * <p>类型：class；源文件：WrapperSupport.java</p>
 * <p>创建时间：2026/12/30 20:21</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
final class WrapperSupport {

    private WrapperSupport() {
    }

    static Object data(final Object body) {
        if (body instanceof WrapperResponse<?> wrapper) {
            return CommonApiError.SUCCESS.getCode().equals(wrapper.code()) ? wrapper.data() : null;
        }
        return body;
    }
}
