package io.stronger.mybatis.json;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/**
 * 将 VARCHAR 中的 JSON 字符串数组映射为 String 列表
 *
 * <p>类型：class；源文件：StringListJsonTypeHandler.java</p>
 * <p>创建时间：2027/01/02 00:03</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
public final class StringListJsonTypeHandler extends BaseTypeHandler<List<String>> {

    private static final JsonListCodec<String> CODEC = JsonListCodec.STRINGS;

    /**
     * 将字符串列表编码为 JSON 数组，保留空字符串、顺序和重复项。完整编码后再绑定参数。
     *
     * @param statement 接收 JSON 文本的预编译语句
     * @param index     从 1 开始的 JDBC 参数序号
     * @param values    待写入的列表，不能为 {@code null}，空列表写为 {@code []}
     * @param jdbcType  MyBatis 传入的 JDBC 类型，本方法统一使用 {@code setString} 绑定文本
     * @throws SQLException 元素为 {@code null} 或类型不是 {@code String}，或 JSON 编码、参数绑定失败
     */
    @Override
    public void setNonNullParameter(final PreparedStatement statement, final int index,
                                    final List<String> values, final JdbcType jdbcType) throws SQLException {
        statement.setString(index, CODEC.encode(values, index));
    }

    /**
     * 按列标签读取结果集中的 JSON 字符串数组，保留前导零、空字符串和重复项。
     *
     * @param rows   已定位到当前行的结果集
     * @param column 查询结果的列标签，未指定别名时使用列名
     * @return 按原顺序排列的字符串列表，SQL NULL 返回 {@code null}，{@code []} 返回空列表
     * @throws SQLException JDBC 读取失败、文本不是单个 JSON 数组或数组含非字符串元素
     */
    @Override
    public List<String> getNullableResult(final ResultSet rows, final String column) throws SQLException {
        return CODEC.decode(rows.getString(column), column);
    }

    /**
     * 按列序号读取结果集中的 JSON 字符串数组，保留前导零、空字符串和重复项。
     *
     * @param rows  已定位到当前行的结果集
     * @param index 从 1 开始的 JDBC 列序号
     * @return 按原顺序排列的字符串列表，SQL NULL 返回 {@code null}，{@code []} 返回空列表
     * @throws SQLException JDBC 读取失败、文本不是单个 JSON 数组或数组含非字符串元素
     */
    @Override
    public List<String> getNullableResult(final ResultSet rows, final int index) throws SQLException {
        return CODEC.decode(rows.getString(index), "JDBC " + index);
    }

    /**
     * 读取存储过程输出参数中的 JSON 字符串数组，保留前导零、空字符串和重复项。
     *
     * @param statement 已执行的存储过程调用语句
     * @param index     从 1 开始的 JDBC 输出参数序号
     * @return 按原顺序排列的字符串列表，SQL NULL 返回 {@code null}，{@code []} 返回空列表
     * @throws SQLException JDBC 读取失败、文本不是单个 JSON 数组或数组含非字符串元素
     */
    @Override
    public List<String> getNullableResult(final CallableStatement statement, final int index) throws SQLException {
        return CODEC.decode(statement.getString(index), "JDBC " + index);
    }
}
