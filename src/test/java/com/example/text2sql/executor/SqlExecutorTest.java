package com.example.text2sql.executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.QueryResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class SqlExecutorTest {

    private JdbcTemplate jdbcTemplate;
    private SqlExecutor executor;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:executor_test;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("DROP TABLE IF EXISTS test_data");
        jdbcTemplate.execute("CREATE TABLE test_data (id INT PRIMARY KEY, name VARCHAR(20))");
        jdbcTemplate.update("INSERT INTO test_data (id, name) VALUES (1, 'a'), (2, 'b'), (3, 'c')");
        executor = new SqlExecutor(jdbcTemplate, properties(2));
    }

    @Test
    void shouldExecuteAndRespectMaxRows() {
        QueryResult result = executor.execute("SELECT id, name FROM test_data ORDER BY id");

        assertThat(result.columns()).containsExactly("ID", "NAME");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0)).containsEntry("ID", 1).containsEntry("NAME", "a");
    }

    @Test
    void shouldReturnColumnsForEmptyResult() {
        QueryResult result = executor.execute("SELECT id, name FROM test_data WHERE id > 100");

        assertThat(result.columns()).containsExactly("ID", "NAME");
        assertThat(result.rows()).isEmpty();
    }

    @Test
    void shouldWrapExecutionError() {
        assertThatThrownBy(() -> executor.execute("SELECT missing_column FROM test_data"))
                .isInstanceOf(SqlExecutionException.class)
                .hasMessageContaining("SQL 执行失败");
    }

    private static Text2SqlProperties properties(int maxRows) {
        return new Text2SqlProperties(
                new Text2SqlProperties.Guard(maxRows, 5, List.of(), List.of()),
                new Text2SqlProperties.Correction(2),
                new Text2SqlProperties.Context(3, Map.of()));
    }
}
