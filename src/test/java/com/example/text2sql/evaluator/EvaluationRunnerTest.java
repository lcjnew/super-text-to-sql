package com.example.text2sql.evaluator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.text2sql.connector.QueryResult;
import com.example.text2sql.correction.PipelineAttempt;
import com.example.text2sql.correction.PipelineResult;
import com.example.text2sql.correction.PipelineTrace;
import com.example.text2sql.correction.Text2SqlException;
import com.example.text2sql.correction.Text2SqlPipeline;
import com.example.text2sql.executor.SqlExecutor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EvaluationRunnerTest {

    private final GoldenSetLoader loader = mock(GoldenSetLoader.class);
    private final Text2SqlPipeline pipeline = mock(Text2SqlPipeline.class);
    private final SqlExecutor executor = mock(SqlExecutor.class);

    private EvaluationRunner runner;

    @BeforeEach
    void setUp() {
        runner = new EvaluationRunner(loader, pipeline, executor, new ResultSetComparator());
        when(loader.load()).thenReturn(List.of(
                new GoldenCase("q001", "问题1", "SELECT 1", 1, List.of("easy"), "easy"),
                new GoldenCase("q002", "问题2", "SELECT 2", 1, List.of("join"), "medium"),
                new GoldenCase("q003", "问题3", "SELECT 3", 1, List.of("join"), "hard"),
                new GoldenCase("q004", "问题4", "SELECT 4", 1, List.of("join", "repair"), "hard")));
        when(executor.execute(anyString())).thenAnswer(invocation -> switch ((String) invocation.getArgument(0)) {
            case "SELECT 1" -> singleValue(1);
            case "SELECT 2" -> singleValue(2);
            case "SELECT 3" -> singleValue(3);
            case "SELECT 4" -> singleValue(4);
            default -> singleValue(0);
        });
    }

    @Test
    void shouldAggregateMetricsAndTags() {
        when(pipeline.ask("问题1")).thenReturn(new PipelineResult(
                "SELECT 1", singleValue(1), false, trace("问题1", "SELECT 1", false, true)));
        when(pipeline.ask("问题2")).thenReturn(new PipelineResult(
                "SELECT 99", singleValue(99), false, trace("问题2", "SELECT 99", false, true)));
        when(pipeline.ask("问题3")).thenThrow(new Text2SqlException(
                "SQL 执行失败", "SELECT 3", trace("问题3", "SELECT 3", true, true)));
        when(pipeline.ask("问题4")).thenReturn(new PipelineResult(
                "SELECT 4", singleValue(4), true, trace("问题4", "SELECT 0", true, true)));

        EvaluationReport report = runner.run(List.of(), List.of());

        assertThat(report.total()).isEqualTo(4);
        assertThat(report.passed()).isEqualTo(2);
        assertThat(report.executionAccuracy()).isEqualTo(0.5);
        assertThat(report.exactMatchCount()).isEqualTo(1);
        assertThat(report.syntaxPassRate()).isEqualTo(1.0);
        assertThat(report.repairAttempted()).isEqualTo(2);
        assertThat(report.repairSuccess()).isEqualTo(1);
        assertThat(report.repairSuccessRate()).isEqualTo(0.5);
        assertThat(report.tagStats())
                .anySatisfy(stat -> {
                    assertThat(stat.tag()).isEqualTo("join");
                    assertThat(stat.total()).isEqualTo(3);
                    assertThat(stat.passed()).isEqualTo(1);
                });
        assertThat(report.toMarkdown())
                .contains("Execution Accuracy")
                .contains("失败用例")
                .contains("q002");
    }

    @Test
    void shouldFilterByIdsAndTags() {
        when(pipeline.ask("问题1")).thenReturn(new PipelineResult(
                "SELECT 1", singleValue(1), false, trace("问题1", "SELECT 1", false, true)));

        EvaluationReport byId = runner.run(List.of("q001"), List.of());
        EvaluationReport byTag = runner.run(List.of(), List.of("join"));

        assertThat(byId.total()).isEqualTo(1);
        assertThat(byId.passed()).isEqualTo(1);
        assertThat(byTag.total()).isEqualTo(3);
    }

    private static QueryResult singleValue(Object value) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("value", value);
        return new QueryResult(List.of("value"), List.of(row), 1);
    }

    private static PipelineTrace trace(String question, String initialSql,
                                       boolean repaired, boolean firstGuardPassed) {
        List<PipelineAttempt> attempts = repaired
                ? List.of(
                        new PipelineAttempt(0, initialSql, firstGuardPassed, false, "首轮失败"),
                        new PipelineAttempt(1, "SELECT 1", true, true, null))
                : List.of(new PipelineAttempt(0, initialSql, firstGuardPassed, true, null));
        return new PipelineTrace(question, initialSql, attempts, 1);
    }
}
