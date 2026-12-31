package example.excelstarter;

import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.dict.spi.ExcelDictOptionsProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.util.List;
import java.util.Map;

/**
 * 启动独立示例并为模拟用户提供允许导出的完整候选
 *
 * <p>类型：class；源文件：ExcelExampleApplication.java</p>
 * <p>创建时间：2026/12/31 22:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
@SpringBootApplication
public class ExcelExampleApplication {

    private static final Logger LOG = LoggerFactory.getLogger(ExcelExampleApplication.class);

    public static void main(final String[] args) {
        SpringApplication.run(ExcelExampleApplication.class, args);
    }

    @Bean
    ExcelDictOptionsProvider excelOptions() {
        return types -> {
            LOG.info("加载订单字典，类型数 {}", types.size());
            return Map.of("channel", List.of(new DictOption("01", "门店"),
                    new DictOption("02", "门店"), new DictOption("03", "=直销, [华东]")));
        };
    }
}
