package com.example.text2sql.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.SchemaInfo;
import com.example.text2sql.connector.SchemaProvider;
import com.example.text2sql.semantic.Example;
import com.example.text2sql.semantic.SemanticProvider;

import org.junit.jupiter.api.Test;

class PromptContextBuilderTest {

    private static final SchemaInfo SCHEMA = new SchemaInfo(List.of(
            new SchemaInfo.TableInfo("anchor", "主播表", List.of(
                    new SchemaInfo.Column("id", "BIGINT", "主播ID", true),
                    new SchemaInfo.Column("nickname", "VARCHAR(64)", "主播昵称", false)))));

    @Test
    void shouldFillAllPromptPlaceholders() {
        Text2SqlProperties properties = properties(List.of(), List.of(),
                Map.of("GMV", "成交额"));

        PromptContext context = builder(properties).build("上个月 GMV 最高的主播");

        assertThat(context.prompt())
                .contains("MYSQL")
                .contains("anchor", "主播表", "主播ID", "主键含义")
                .contains("GMV", "成交额")
                .contains("有多少主播", "SELECT COUNT(*) FROM anchor")
                .contains("上个月 GMV 最高的主播")
                .doesNotContain("{dialect}", "{schema}", "{glossary}", "{examples}", "{question}");
        assertThat(context.schema()).contains("CREATE TABLE anchor", "COMMENT '主播ID'");
    }

    @Test
    void shouldFilterBlockedTablesFromPrompt() {
        Text2SqlProperties properties = properties(List.of("anchor"), List.of(), Map.of());

        PromptContext context = builder(properties).build("有多少主播");

        assertThat(context.schema()).isEqualTo("（无可用表）");
        assertThat(context.prompt()).doesNotContain("CREATE TABLE anchor");
    }

    @Test
    void shouldBuildRepairPromptWithPreviousSqlAndError() {
        PromptContext context = builder(properties(List.of(), List.of(), Map.of()))
                .build("有多少主播");

        String repair = builder(properties(List.of(), List.of(), Map.of()))
                .buildRepairPrompt(context, "SELECT * FROM missing", "Unknown column 'x'");

        assertThat(repair)
                .contains("SELECT * FROM missing", "Unknown column 'x'", "anchor")
                .doesNotContain("{previousSql}", "{error}", "{schema}");
    }

    private static Text2SqlProperties properties(List<String> blocked, List<String> allowed,
                                                 Map<String, String> glossary) {
        return new Text2SqlProperties(
                new Text2SqlProperties.Guard(1000, 10, blocked, allowed),
                new Text2SqlProperties.Correction(2),
                new Text2SqlProperties.Context(3, glossary));
    }

    private static PromptContextBuilder builder(Text2SqlProperties properties) {
        SchemaProvider schemaProvider = () -> SCHEMA;
        SemanticProvider semanticProvider = new SemanticProvider() {
            @Override
            public Optional<String> fieldMeaning(String table, String column) {
                return "id".equals(column) ? Optional.of("主键含义") : Optional.empty();
            }

            @Override
            public Optional<String> metricDefinition(String metricName) {
                return Optional.empty();
            }

            @Override
            public List<Example> fewShotExamples(String question, int topK) {
                return List.of(new Example("有多少主播", "SELECT COUNT(*) FROM anchor"));
            }
        };
        return new PromptContextBuilder(schemaProvider, semanticProvider, properties);
    }
}
