package com.example.text2sql.correction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.QueryResult;
import com.example.text2sql.connector.SchemaInfo;
import com.example.text2sql.connector.SchemaProvider;
import com.example.text2sql.context.PromptContextBuilder;
import com.example.text2sql.executor.SqlExecutionException;
import com.example.text2sql.executor.SqlExecutor;
import com.example.text2sql.generator.SqlExtractor;
import com.example.text2sql.generator.SqlGenerator;
import com.example.text2sql.guard.SqlGuard;
import com.example.text2sql.semantic.NoopSemanticProvider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

class Text2SqlPipelineTest {

    private static final SchemaInfo SCHEMA = new SchemaInfo(List.of(
            new SchemaInfo.TableInfo("anchor", "主播表", List.of(
                    new SchemaInfo.Column("id", "BIGINT", "主播ID", true)))));

    private static final QueryResult RESULT = new QueryResult(
            List.of("id"), List.of(Map.of("id", 1L)), 3);

    private final ChatModel chatModel = mock(ChatModel.class);
    private final SqlExecutor executor = mock(SqlExecutor.class);

    private Text2SqlPipeline pipeline;

    @BeforeEach
    void setUp() {
        when(chatModel.getDefaultOptions()).thenReturn(ChatOptions.builder().build());
        pipeline = pipeline(properties(2));
    }

    @Test
    void shouldRunWholeChainAndMarkNotRepaired() {
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("""
                ```sql
                SELECT * FROM anchor
                ```
                """));
        when(executor.execute(anyString())).thenReturn(RESULT);

        PipelineResult result = pipeline.ask("有哪些主播");

        assertThat(result.repaired()).isFalse();
        assertThat(result.sql()).containsIgnoringCase("LIMIT 1000");
        assertThat(result.result()).isEqualTo(RESULT);
        assertThat(result.trace().initialSql()).isEqualTo("SELECT * FROM anchor");
        assertThat(result.trace().repairRounds()).isZero();
        assertThat(result.trace().firstGuardPassed()).isTrue();
        verify(executor).execute(contains("LIMIT 1000"));
    }

    @Test
    void shouldRepairWhenGuardRejectsBlockedTable() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(reply("SELECT * FROM secret_table"))
                .thenReturn(reply("SELECT * FROM anchor"));
        when(executor.execute(anyString())).thenReturn(RESULT);

        PipelineResult result = pipeline.ask("有哪些主播");

        assertThat(result.repaired()).isTrue();
        assertThat(result.sql()).containsIgnoringCase("anchor");
        assertThat(result.trace().repairRounds()).isEqualTo(1);
        assertThat(result.trace().firstGuardPassed()).isFalse();
        assertThat(result.trace().attempts()).hasSize(2);
        verify(chatModel, times(2)).call(any(Prompt.class));
        verify(executor, times(1)).execute(anyString());
    }

    @Test
    void shouldRepairWhenExecutionFails() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(reply("SELECT * FROM anchor"))
                .thenReturn(reply("SELECT id FROM anchor"));
        when(executor.execute(anyString()))
                .thenThrow(new SqlExecutionException("SQL 执行失败: Unknown column 'x'",
                        new RuntimeException("Unknown column 'x'")))
                .thenReturn(RESULT);

        PipelineResult result = pipeline.ask("有哪些主播");

        assertThat(result.repaired()).isTrue();
        assertThat(result.sql()).containsIgnoringCase("SELECT id");
        assertThat(result.trace().repairRounds()).isEqualTo(1);
        assertThat(result.trace().attempts().get(0).guardPassed()).isTrue();
        assertThat(result.trace().attempts().get(0).executed()).isFalse();
        verify(executor, times(2)).execute(anyString());
    }

    @Test
    void shouldFailAfterMaxRepairRounds() {
        Text2SqlPipeline limited = pipeline(properties(1));
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("SELECT * FROM secret_table"));

        assertThatThrownBy(() -> limited.ask("有哪些主播"))
                .isInstanceOf(Text2SqlException.class)
                .hasMessageContaining("已重试 1 轮")
                .isInstanceOfSatisfying(Text2SqlException.class, e -> {
                    assertThat(e.trace()).isNotNull();
                    assertThat(e.trace().repairRounds()).isEqualTo(1);
                    assertThat(e.trace().attempts()).hasSize(2);
                });

        verify(chatModel, times(2)).call(any(Prompt.class));
        verify(executor, never()).execute(anyString());
    }

    private Text2SqlPipeline pipeline(Text2SqlProperties properties) {
        SchemaProvider schemaProvider = () -> SCHEMA;
        PromptContextBuilder contextBuilder =
                new PromptContextBuilder(schemaProvider, new NoopSemanticProvider(), properties);
        SqlGenerator generator = new SqlGenerator(ChatClient.builder(chatModel).build());
        return new Text2SqlPipeline(contextBuilder, generator, new SqlExtractor(),
                new SqlGuard(properties), executor, properties);
    }

    private static Text2SqlProperties properties(int maxRounds) {
        return new Text2SqlProperties(
                new Text2SqlProperties.Guard(1000, 10, List.of("secret_table"), List.of()),
                new Text2SqlProperties.Correction(maxRounds),
                new Text2SqlProperties.Context(3, Map.of()));
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
