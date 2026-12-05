package com.example.text2sql.context;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.Dialect;
import com.example.text2sql.connector.SchemaInfo;
import com.example.text2sql.connector.SchemaProvider;
import com.example.text2sql.semantic.Example;
import com.example.text2sql.semantic.SemanticProvider;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 把库结构、方言、业务术语、Few-shot 示例组装成 Prompt。
 *
 * <p>职责边界：只负责"把上下文变成文本"，不关心模型调用。Schema 来源由
 * {@link SchemaProvider} 决定，业务术语与示例由 {@link SemanticProvider} 提供，
 * 配置项见 {@link Text2SqlProperties}。</p>
 */
@Component
public class PromptContextBuilder {

    private static final String GENERATE_TEMPLATE = "prompts/generate-sql.st";
    private static final String REPAIR_TEMPLATE = "prompts/repair-sql.st";

    private final SchemaProvider schemaProvider;
    private final SemanticProvider semanticProvider;
    private final Text2SqlProperties properties;
    private final String generateTemplate;
    private final String repairTemplate;

    public PromptContextBuilder(SchemaProvider schemaProvider,
                                SemanticProvider semanticProvider,
                                Text2SqlProperties properties) {
        this.schemaProvider = schemaProvider;
        this.semanticProvider = semanticProvider;
        this.properties = properties;
        this.generateTemplate = readClasspath(GENERATE_TEMPLATE);
        this.repairTemplate = readClasspath(REPAIR_TEMPLATE);
    }

    /** 构建一次问答的上下文与主 Prompt。 */
    public PromptContext build(String question) {
        SchemaInfo schemaInfo = schemaProvider.load();
        List<SchemaInfo.TableInfo> visibleTables = visibleTables(schemaInfo);

        String dialect = Dialect.MYSQL.name();
        String schemaText = renderSchema(visibleTables);
        String glossaryText = renderGlossary(visibleTables);
        String examplesText = renderExamples(question);

        Map<String, String> values = new LinkedHashMap<>();
        values.put("dialect", dialect);
        values.put("schema", schemaText);
        values.put("glossary", glossaryText);
        values.put("examples", examplesText);
        values.put("question", question);

        return new PromptContext(question, dialect, schemaText, glossaryText, examplesText,
                render(generateTemplate, values));
    }

    /** 校验/执行失败后，用原始上下文 + 上一次 SQL + 报错构造修复 Prompt。 */
    public String buildRepairPrompt(PromptContext context, String previousSql, String error) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("dialect", context.dialect());
        values.put("schema", context.schema());
        values.put("glossary", context.glossary());
        values.put("examples", context.examples());
        values.put("question", context.question());
        values.put("previousSql", previousSql);
        values.put("error", error == null ? "" : error);
        return render(repairTemplate, values);
    }

    private List<SchemaInfo.TableInfo> visibleTables(SchemaInfo schemaInfo) {
        Set<String> blocked = normalizeTableNames(properties.guard().blockedTables());
        Set<String> allowed = normalizeTableNames(properties.guard().allowedTables());
        return schemaInfo.tables().stream()
                .filter(table -> allowed.isEmpty() || allowed.contains(normalizeTableName(table.name())))
                .filter(table -> !blocked.contains(normalizeTableName(table.name())))
                .toList();
    }

    private Set<String> normalizeTableNames(List<String> names) {
        return names.stream()
                .map(PromptContextBuilder::normalizeTableName)
                .collect(Collectors.toSet());
    }

    private static String normalizeTableName(String name) {
        if (name == null) {
            return "";
        }
        String normalized = name.trim().replace("`", "").replace("\"", "");
        int dot = normalized.lastIndexOf('.');
        if (dot >= 0) {
            normalized = normalized.substring(dot + 1);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    private String renderSchema(List<SchemaInfo.TableInfo> tables) {
        if (tables.isEmpty()) {
            return "（无可用表）";
        }
        StringBuilder text = new StringBuilder();
        for (SchemaInfo.TableInfo table : tables) {
            text.append("-- 表 ").append(table.name());
            if (hasText(table.comment())) {
                text.append("：").append(table.comment());
            }
            text.append('\n').append("CREATE TABLE ").append(table.name()).append(" (\n");
            List<String> columnLines = new ArrayList<>();
            for (SchemaInfo.Column column : table.columns()) {
                StringBuilder line = new StringBuilder("  ")
                        .append(column.name()).append(' ').append(column.type());
                if (column.primaryKey()) {
                    line.append(" PRIMARY KEY");
                }
                if (hasText(column.comment())) {
                    line.append(" COMMENT '").append(column.comment().replace("'", "''")).append('\'');
                }
                columnLines.add(line.toString());
            }
            text.append(String.join(",\n", columnLines)).append("\n);\n");
        }
        return text.toString().stripTrailing();
    }

    private String renderGlossary(List<SchemaInfo.TableInfo> tables) {
        Map<String, String> terms = new LinkedHashMap<>(properties.context().glossary());
        for (SchemaInfo.TableInfo table : tables) {
            for (SchemaInfo.Column column : table.columns()) {
                String key = table.name() + "." + column.name();
                if (terms.containsKey(key)) {
                    continue;
                }
                Optional<String> meaning = semanticProvider.fieldMeaning(table.name(), column.name());
                meaning.ifPresent(value -> terms.putIfAbsent(key, value));
            }
        }
        if (terms.isEmpty()) {
            return "（无）";
        }
        return terms.entrySet().stream()
                .map(entry -> "- " + entry.getKey() + "：" + entry.getValue())
                .collect(Collectors.joining("\n"));
    }

    private String renderExamples(String question) {
        List<Example> examples = semanticProvider.fewShotExamples(question, properties.context().fewShotTopK());
        if (examples == null || examples.isEmpty()) {
            return "（无）";
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < examples.size(); i++) {
            Example example = examples.get(i);
            text.append("示例 ").append(i + 1).append('\n')
                    .append("问题：").append(example.question()).append('\n')
                    .append("SQL：").append(example.sql());
            if (i < examples.size() - 1) {
                text.append("\n\n");
            }
        }
        return text.toString();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 占位符替换。用字面量替换，避免 SQL / 报错中的特殊字符被模板引擎转义。 */
    private static String render(String template, Map<String, String> values) {
        String result = template;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }

    private static String readClasspath(String location) {
        try {
            return new ClassPathResource(location).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("读取 Prompt 模板失败: " + location, e);
        }
    }
}
