package example.dict;

import io.stronger.dict.DictKey;
import io.stronger.dict.DictLoadException;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 用本地样例数据模拟批量查询渠道及加载失败
 *
 * <p>类型：class；源文件：ChannelService.java</p>
 * <p>创建时间：2026/12/30 20:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
@Service
public class ChannelService {

    private static final Map<String, String> CHANNELS = Map.of("01", "小程序", "02", "门店");

    public Map<DictKey, String> loadLabels(final Set<DictKey> keys) {
        final var labels = new HashMap<DictKey, String>();
        for (final var key : keys) {
            if (!"channel".equals(key.type()) || "offline".equals(key.code())) {
                throw new DictLoadException("模拟渠道查询失败");
            }
            final String label = CHANNELS.get(key.code());
            if (label != null) {
                labels.put(key, label);
            }
        }
        return labels;
    }
}
