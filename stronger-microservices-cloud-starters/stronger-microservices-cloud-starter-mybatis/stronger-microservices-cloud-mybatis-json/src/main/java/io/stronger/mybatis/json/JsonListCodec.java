package io.stronger.mybatis.json;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.exc.InputCoercionException;

import java.io.IOException;
import java.io.StringWriter;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 逐项校验单个 JSON 数组，在完整转换后才交付结果
 *
 * <p>类型：class；源文件：JsonListCodec.java</p>
 * <p>创建时间：2027/01/02 00:03</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/02
 */
final class JsonListCodec<E> {

    private static final JsonFactory FACTORY = new JsonFactory();
    private static final int ROOT = -1;

    static final JsonListCodec<String> STRINGS = new JsonListCodec<>(String.class, JsonToken.VALUE_STRING);
    static final JsonListCodec<Long> LONGS = new JsonListCodec<>(Long.class, JsonToken.VALUE_NUMBER_INT);

    private final Class<E> type;
    private final JsonToken token;

    private JsonListCodec(final Class<E> type, final JsonToken token) {
        this.type = type;
        this.token = token;
    }

    /**
     * @param text JDBC 返回的列文本，只有 SQL NULL 对应 null
     * @param column 列名或从 1 开始的 JDBC 序号
     * @return 保留原始顺序与重复项的列表，SQL NULL 返回 null
     * @throws SQLException 根节点、元素类型、取值范围或数组结构错误
     */
    List<E> decode(final String text, final String column) throws SQLException {
        if (text == null) {
            return null;
        }
        final var values = new ArrayList<E>();
        int position = ROOT;
        try (final var parser = FACTORY.createParser(text)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                throw failure("读取", column, position, "预期单个数组");
            }
            while (true) {
                position = values.size();
                final var current = parser.nextToken();
                if (current == JsonToken.END_ARRAY) {
                    break;
                }
                if (current != token) {
                    throw failure("读取", column, position, "元素类型错误");
                }
                // 先校验标记，防止数字、字符串或浮点数之间发生隐式转换。
                values.add(type.cast(current == JsonToken.VALUE_STRING ? parser.getText() : parser.getLongValue()));
            }
            position = ROOT;
            if (parser.nextToken() != null) {
                throw failure("读取", column, position, "数组后存在额外内容");
            }
            return values;
        } catch (final InputCoercionException ex) {
            throw failure("读取", column, position, "整数越界");
        } catch (final IOException ex) {
            // 解析异常可能携带列值或输入片段，不向外传递原异常链。
            throw failure("读取", column, position, "JSON 结构错误");
        }
    }

    /**
     * @param values 非空引用，逐项检查实际运行时类型
     * @param index 待绑定的 JDBC 参数序号
     * @return 完整数组文本
     * @throws SQLException 元素为空、类型不符或编码失败
     */
    String encode(final List<?> values, final int index) throws SQLException {
        final var output = new StringWriter();
        int offset = 0;
        try (final var generator = FACTORY.createGenerator(output)) {
            generator.writeStartArray();
            for (final Object value : values) {
                if (!type.isInstance(value)) {
                    throw failure("写入", "JDBC " + index, offset, "元素为空或类型错误");
                }
                if (value instanceof String string) {
                    generator.writeString(string);
                } else {
                    generator.writeNumber((Long) value);
                }
                offset++;
            }
            generator.writeEndArray();
        } catch (final IOException ex) {
            throw failure("写入", "JDBC " + index, offset, "JSON 编码失败");
        }
        return output.toString();
    }

    private SQLException failure(final String operation, final String column, final int offset,
                                 final String reason) {
        final String position = offset == ROOT ? "根节点" : "元素下标 " + offset;
        return new SQLException(operation + " " + column + "，" + position + "，预期 List<"
                + type.getSimpleName() + ">，" + reason);
    }
}
