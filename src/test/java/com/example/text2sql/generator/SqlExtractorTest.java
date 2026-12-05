package com.example.text2sql.generator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SqlExtractorTest {

    private final SqlExtractor extractor = new SqlExtractor();

    @Test
    void shouldExtractFromFencedBlockAndIgnoreProse() {
        String output = """
                好的，SQL 如下：
                ```sql
                SELECT * FROM anchor
                ```
                这条 SQL 会返回全部主播。
                """;

        String sql = extractor.extract(output);

        assertThat(sql).isEqualToIgnoringCase("SELECT * FROM anchor");
    }

    @Test
    void shouldExtractWhenProseComesBeforeSql() {
        String sql = extractor.extract("这里是查询：SELECT id FROM anchor");

        assertThat(sql).isEqualToIgnoringCase("SELECT id FROM anchor");
    }

    @Test
    void shouldDropTrailingExplanationLines() {
        String output = """
                SELECT id FROM anchor
                这条语句用于列出主播 ID。
                """;

        String sql = extractor.extract(output);

        assertThat(sql).isEqualToIgnoringCase("SELECT id FROM anchor");
    }

    @Test
    void shouldRejectMultipleStatements() {
        assertThatThrownBy(() -> extractor.extract("SELECT 1; SELECT 2"))
                .isInstanceOf(SqlGenerationException.class)
                .hasMessageContaining("2 条");
    }

    @Test
    void shouldRejectNonSelectStatement() {
        assertThatThrownBy(() -> extractor.extract("DELETE FROM anchor"))
                .isInstanceOf(SqlGenerationException.class)
                .hasMessageContaining("SELECT");
    }

    @Test
    void shouldRejectEmptyOutput() {
        assertThatThrownBy(() -> extractor.extract("   "))
                .isInstanceOf(SqlGenerationException.class);
    }
}
