package com.example.text2sql.evaluator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.example.text2sql.config.Text2SqlEvaluationProperties;
import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.QueryResult;
import com.example.text2sql.correction.PipelineAttempt;
import com.example.text2sql.correction.PipelineResult;
import com.example.text2sql.correction.PipelineTrace;
import com.example.text2sql.correction.Text2SqlPipeline;
import com.example.text2sql.executor.SqlExecutor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class EvaluationRunnerH2Test {

    private JdbcTemplate jdbcTemplate;
    private SqlExecutor executor;
    private GoldenSetLoader loader;

    @BeforeEach
    void setUp() throws Exception {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:evaluation_test;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("DROP TABLE IF EXISTS live_sales");
        jdbcTemplate.execute("DROP TABLE IF EXISTS anchor");
        jdbcTemplate.execute("CREATE TABLE anchor ("
                + "id BIGINT PRIMARY KEY, nickname VARCHAR(64) NOT NULL, signed_date DATE)");
        jdbcTemplate.execute("CREATE TABLE live_sales ("
                + "id BIGINT PRIMARY KEY, anchor_id BIGINT NOT NULL, "
                + "gmv DECIMAL(12,2) NOT NULL, pay_date DATE NOT NULL)");
        try (var connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new ClassPathResource("eval/sample-db/data.sql"));
        }

        executor = new SqlExecutor(jdbcTemplate, properties());
        loader = new GoldenSetLoader(new DefaultResourceLoader(),
                new Text2SqlEvaluationProperties(Text2SqlEvaluationProperties.DEFAULT_LOCATION));
    }

    @Test
    void shouldPassAllGoldenCasesWithPerfectModel() {
        List<GoldenCase> cases = loader.load();
        Map<String, GoldenCase> byQuestion = cases.stream()
                .collect(Collectors.toMap(GoldenCase::question, Function.identity()));

        Text2SqlPipeline pipeline = mock(Text2SqlPipeline.class);
        when(pipeline.ask(anyString())).thenAnswer(invocation -> {
            String question = invocation.getArgument(0);
            GoldenCase goldenCase = byQuestion.get(question);
            QueryResult result = executor.execute(goldenCase.goldenSql());
            PipelineTrace trace = new PipelineTrace(question, goldenCase.goldenSql(),
                    List.of(new PipelineAttempt(0, goldenCase.goldenSql(), true, true, null)), 1);
            return new PipelineResult(goldenCase.goldenSql(), result, false, trace);
        });

        EvaluationReport report = new EvaluationRunner(loader, pipeline, executor,
                new ResultSetComparator()).run(List.of(), List.of());

        assertThat(report.total()).isEqualTo(20);
        assertThat(report.passed()).isEqualTo(20);
        assertThat(report.executionAccuracy()).isEqualTo(1.0);
        assertThat(report.exactMatchRate()).isEqualTo(1.0);
        assertThat(report.syntaxPassRate()).isEqualTo(1.0);
        assertThat(report.repairAttempted()).isZero();
        assertThat(report.cases()).allSatisfy(caseResult ->
                assertThat(caseResult.failureReason()).isNull());
    }

    @Test
    void goldenSetRowsShouldMatchExpectedResultRows() {
        Map<String, GoldenCase> cases = loader.load().stream()
                .collect(Collectors.toMap(GoldenCase::id, Function.identity()));

        for (GoldenCase goldenCase : cases.values()) {
            QueryResult result = executor.execute(goldenCase.goldenSql());
            if (goldenCase.expectedResultRows() != null) {
                assertThat(result.rowCount())
                        .as("用例 %s 的黄金 SQL 行数应与 expected_result_rows 一致", goldenCase.id())
                        .isEqualTo(goldenCase.expectedResultRows());
            }
        }
    }

    private static Text2SqlProperties properties() {
        return new Text2SqlProperties(
                new Text2SqlProperties.Guard(1000, 10, List.of(), List.of()),
                new Text2SqlProperties.Correction(2),
                new Text2SqlProperties.Context(3, Map.of()));
    }
}
