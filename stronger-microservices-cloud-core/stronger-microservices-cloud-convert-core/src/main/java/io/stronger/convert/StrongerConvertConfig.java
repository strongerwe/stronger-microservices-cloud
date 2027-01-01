package io.stronger.convert;

import org.mapstruct.MapperConfig;
import org.mapstruct.ReportingPolicy;

/**
 * 业务转换器的共享配置，编译时检查未映射的目标属性
 *
 * <p>类型：interface；源文件：StrongerConvertConfig.java</p>
 * <p>创建时间：2027/01/01 10:16</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
@MapperConfig(unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface StrongerConvertConfig {
}
