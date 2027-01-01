package example.json;

import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.StringTypeHandler;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 示例应用独有的标签前缀规则，仅用于 host_tags 列
 *
 * <p>类型：class；源文件：HostTagHandler.java</p>
 * <p>创建时间：2027/01/02 00:05</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
public final class HostTagHandler extends StringTypeHandler {

    private static final String PREFIX = "host:";

    @Override
    public void setNonNullParameter(final PreparedStatement statement, final int index, final String tag,
                                    final JdbcType jdbcType) throws SQLException {
        statement.setString(index, PREFIX + tag);
    }

    @Override
    public String getNullableResult(final ResultSet rows, final String column) throws SQLException {
        return decode(rows.getString(column));
    }

    @Override
    public String getNullableResult(final ResultSet rows, final int index) throws SQLException {
        return decode(rows.getString(index));
    }

    @Override
    public String getNullableResult(final CallableStatement statement, final int index) throws SQLException {
        return decode(statement.getString(index));
    }

    private static String decode(final String tag) {
        return tag != null && tag.startsWith(PREFIX) ? tag.substring(PREFIX.length()) : tag;
    }
}
