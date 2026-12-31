package example.dict;

/**
 * 在订单原码之外声明默认模式写入的标签属性
 *
 * <p>类型：class；源文件：OrderVO.java</p>
 * <p>创建时间：2026/12/30 20:27</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/30
 */
public class OrderVO extends OrderCodes {

    private String statusLabel;
    private String channelLabel;

    public OrderVO(final String status, final String channel) {
        super(status, channel);
    }

    public String getStatusLabel() {
        return statusLabel;
    }

    public void setStatusLabel(final String statusLabel) {
        this.statusLabel = statusLabel;
    }

    public String getChannelLabel() {
        return channelLabel;
    }

    public void setChannelLabel(final String channelLabel) {
        this.channelLabel = channelLabel;
    }
}
