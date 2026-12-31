package io.stronger.excel.dict;

import io.stronger.excel.dict.exception.ExcelDictException;
import io.stronger.excel.dict.model.DictOption;
import io.stronger.excel.model.Dropdown;
import io.stronger.excel.model.TextConversion;
import io.stronger.excel.model.TextGroup;
import io.stronger.excel.model.ValidationError;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.stronger.excel.dict.exception.ExcelDictException.Reason.*;

/**
 * 在本次操作内按类型共享有序编码表，只为实际声明的模式创建反查索引
 *
 * <p>类型：class；源文件：OptionIndex.java</p>
 * <p>创建时间：2026/12/31 17:45</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2026/12/31
 */
final class OptionIndex {

    private final Map<String, String> labels = new LinkedHashMap<>();
    private final String type;
    private final boolean writing;
    private Map<String, String> choices;
    private Dropdown dropdown;
    private Map<String, String> codes;

    OptionIndex(final String type, final List<DictOption> options, final boolean writing) {
        this.type = type;
        this.writing = writing;
        for (final var item : options) {
            if (!DictSource.valid(item)) {
                throw new ExcelDictException(INVALID_OPTION);
            }
            if (labels.putIfAbsent(item.code(), item.label()) != null) {
                throw new ExcelDictException(DUPLICATE_CODE);
            }
        }
    }

    TextGroup choice(final String header) {
        if (choices == null) {
            if (writing && labels.isEmpty()) {
                throw new ExcelDictException(EMPTY_CHOICE);
            }
            choices = new LinkedHashMap<>();
            for (final String code : labels.keySet()) {
                if (choices.putIfAbsent(display(code), code) != null) {
                    throw new ExcelDictException(CHOICE_COLLISION);
                }
            }
            dropdown = new Dropdown(type, List.copyOf(choices.keySet()));
        }
        return new TextGroup(List.of(header), code -> Collections.singletonList(code == null ? null : display(code)),
                cells -> {
                    final String item = cells.getFirst();
                    final String code = choices.get(item);
                    return item == null || code != null ? success(code)
                            : failure(header, "DICT_CHOICE_INVALID", "请选择有效的完整选项");
                }, dropdown);
    }

    TextGroup label(final String header) {
        if (codes == null) {
            codes = new HashMap<>();
            for (final var item : labels.entrySet()) {
                if (codes.containsKey(item.getValue())) {
                    if (writing) {
                        throw new ExcelDictException(AMBIGUOUS_LABEL);
                    }
                    // 显式保留该键，区分同名多码与完全未命中。
                    codes.put(item.getValue(), null);
                } else {
                    codes.put(item.getValue(), item.getKey());
                }
            }
        }
        return new TextGroup(List.of(header), code -> Collections.singletonList(code == null ? null : knownLabel(code)),
                cells -> {
                    final String text = cells.getFirst();
                    if (text == null) {
                        return success(null);
                    }
                    if (!codes.containsKey(text)) {
                        return failure(header, "DICT_LABEL_UNKNOWN", "未找到该标签");
                    }
                    final String code = codes.get(text);
                    return code == null ? failure(header, "DICT_LABEL_AMBIGUOUS", "标签对应多个编码")
                            : success(code);
                }, null);
    }

    TextGroup pair(final String codeHeader, final String labelHeader) {
        return new TextGroup(List.of(codeHeader, labelHeader), code -> Arrays.asList(code, labels.get(code)),
                cells -> {
                    final String code = cells.getFirst();
                    if (code == null && cells.getLast() != null) {
                        return failure(codeHeader, "DICT_CODE_MISSING", "缺少编码");
                    }
                    return code == null || labels.containsKey(code) ? success(code)
                            : failure(codeHeader, "DICT_CODE_UNKNOWN", "未找到该编码");
                }, null);
    }

    private String display(final String code) {
        return knownLabel(code) + " [" + code + "]";
    }

    private String knownLabel(final String code) {
        final String label = labels.get(code);
        if (label == null) {
            throw new IllegalArgumentException("无法导出未识别的编码");
        }
        return label;
    }

    private static TextConversion success(final String code) {
        return new TextConversion(code, null);
    }

    private static TextConversion failure(final String column, final String code, final String message) {
        return new TextConversion(null, new ValidationError(column, code, message));
    }
}
