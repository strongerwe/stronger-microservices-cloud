package io.stronger.convert;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.ap.MappingProcessor;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 通过真实编译诊断验证共享配置能发现遗漏的响应字段
 *
 * <p>类型：class；源文件：StrongerConvertConfigTest.java</p>
 * <p>创建时间：2027/01/01 10:17</p>
 *
 * @author stronger
 * @version 0.0.1
 * @since 2027/01/01
 */
class StrongerConvertConfigTest {

    @Test
    void rejectsUnmappedTargetUntilAnExplicitMappingIsProvided(@TempDir final Path work) throws IOException {
        final String original;
        try (final var input = getClass().getResourceAsStream("/fixture/OrderConvert.java")) {
            assertNotNull(input);
            original = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        final var extended = original.replace("Response(long orderId, String status)",
                "Response(long orderId, String status, String displayText)");
        final var fixed = extended.replace("Response toResponse(",
                "@Mapping(target = \"displayText\", source = \"status\")\n    Response toResponse(");

        assertEquals(List.of(), compile(work.resolve("original"), original));
        final var errors = compile(work.resolve("missing"), extended);
        assertEquals(1, errors.size(), errors::toString);
        assertTrue(errors.getFirst().contains("Unmapped target property")
                && errors.getFirst().contains("displayText"), errors::toString);
        assertEquals(List.of(), compile(work.resolve("fixed"), fixed));
    }

    /**
     * @param directory 每种输入独享的源码、生成代码和类文件目录
     * @param source 独立消费方的接口声明
     * @return 本次编译的错误消息，成功时为空列表
     */
    private static List<String> compile(final Path directory, final String source) throws IOException {
        final var compiler = ToolProvider.getSystemJavaCompiler();
        final var messages = new DiagnosticCollector<JavaFileObject>();
        final var file = Files.createDirectories(directory).resolve("OrderConvert.java");
        Files.writeString(file, source);
        try (final var files = compiler.getStandardFileManager(messages, Locale.ROOT, StandardCharsets.UTF_8)) {
            final var task = compiler.getTask(null, files, messages, List.of("-d", directory.toString()),
                    null, files.getJavaFileObjects(file));
            task.setProcessors(List.of(new MappingProcessor()));
            final var success = task.call();
            final var errors = messages.getDiagnostics().stream()
                    .filter(message -> message.getKind() == Diagnostic.Kind.ERROR)
                    .map(message -> message.getMessage(Locale.ROOT)).toList();
            assertEquals(success, errors.isEmpty(), errors::toString);
            if (success) {
                assertTrue(Files.isRegularFile(directory.resolve("fixture/OrderConvertImpl.class")));
            }
            return errors;
        }
    }
}
