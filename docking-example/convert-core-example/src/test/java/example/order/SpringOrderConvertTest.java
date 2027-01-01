package example.order;

import example.order.convert.OrderConvert;
import io.stronger.convert.StrongerConvertConfig;
import org.junit.jupiter.api.Test;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 验证选择 Spring 组件模型后可以按接口注入订单转换器
 *
 * <p>类型：class；源文件：SpringOrderConvertTest.java</p>
 * <p>创建时间：2027/01/01 10:22</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class SpringOrderConvertTest {

    /**
     * 在测试应用中以 Spring 组件模型复用订单映射
     *
     * <p>类型：interface；源文件：SpringOrderConvertTest.java</p>
     * <p>创建时间：2027/01/01 10:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    @Mapper(config = StrongerConvertConfig.class, componentModel = "spring")
    interface SpringOrderConvert extends OrderConvert {
    }

    /**
     * 通过构造器接收订单转换接口的消费端
     *
     * <p>类型：record；源文件：SpringOrderConvertTest.java</p>
     * <p>创建时间：2027/01/01 10:22</p>
     *
     * @author stronger
     * @version 0.0.1
     * @since 2027/01/01
     */
    record OrderService(OrderConvert converter) {
    }

    @Test
    void injectsTheGeneratedComponentThroughTheBusinessInterface() {
        try (final var context = new AnnotationConfigApplicationContext()) {
            context.scan("example.order");
            context.register(OrderService.class);
            context.refresh();
            final var converter = context.getBean(OrderService.class).converter();
            final var order = ConvertExample.orders().items().getFirst();
            assertEquals(Mappers.getMapper(OrderConvert.class).toResponse(order), converter.toResponse(order));
        }
    }
}
