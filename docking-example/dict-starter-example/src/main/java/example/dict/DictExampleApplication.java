package example.dict;

import io.stronger.dict.DictProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * 启动字典示例并将已有的批量服务接入字典组件
 *
 * <p>类型：class；源文件：DictExampleApplication.java</p>
 * <p>创建时间：2026/12/30 20:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@SpringBootApplication
public class DictExampleApplication {

    public static void main(final String[] args) {
        SpringApplication.run(DictExampleApplication.class, args);
    }

    @Bean
    DictProvider businessDictProvider(final ChannelService service) {
        return service::loadLabels;
    }
}
