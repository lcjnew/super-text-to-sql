package com.example.text2sql.guard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import com.example.text2sql.config.Text2SqlProperties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SqlGuardTest {

    private static SqlGuard guard() {
        return guard(List.of(), List.of());
    }

    private static SqlGuard guard(List<String> blocked, List<String> allowed) {
        Text2SqlProperties properties = new Text2SqlProperties(
                new Text2SqlProperties.Guard(1000, 10, blocked, allowed),
                new Text2SqlProperties.Correction(2),
                new Text2SqlProperties.Context(3, Map.of()));
        return new SqlGuard(properties);
    }

    @Test
    void shouldAppendLimitWhenMissing() {
        String sql = guard().validate("SELECT id FROM anchor");

        assertThat(sql).containsIgnoringCase("LIMIT 1000");
    }

    @Test
    void shouldKeepSmallerLimit() {
        String sql = guard().validate("SELECT id FROM anchor LIMIT 10");

        assertThat(sql).containsIgnoringCase("LIMIT 10");
        assertThat(sql).doesNotContain("LIMIT 1000");
    }

    @Test
    void shouldClampLargerLimit() {
        String sql = guard().validate("SELECT id FROM anchor LIMIT 5000");

        assertThat(sql).containsIgnoringCase("LIMIT 1000");
        assertThat(sql).doesNotContain("5000");
    }

    @Test
    void shouldAllowUnion() {
        String sql = guard().validate(
                "SELECT id FROM anchor UNION SELECT id FROM live_sales");

        assertThat(sql).containsIgnoringCase("UNION");
        assertThat(sql).containsIgnoringCase("LIMIT 1000");
    }

    @Test
    void shouldAllowCteAndIgnoreCteAliasInWhitelist() {
        String sql = guard(List.of(), List.of("anchor")).validate(
                "WITH t AS (SELECT id FROM anchor) SELECT * FROM t");

        assertThat(sql).containsIgnoringCase("WITH");
        assertThat(sql).containsIgnoringCase("LIMIT 1000");
    }

    @Test
    void shouldRejectBlockedTableInSubquery() {
        SqlGuard guard = guard(List.of("secret_table"), List.of());

        assertThatThrownBy(() -> guard.validate(
                "SELECT * FROM (SELECT * FROM secret_table) s"))
                .isInstanceOf(SqlGuardException.class)
                .hasMessageContaining("secret_table");
    }

    @Test
    void shouldEnforceAllowedTables() {
        SqlGuard guard = guard(List.of(), List.of("anchor"));

        assertThatThrownBy(() -> guard.validate("SELECT * FROM live_sales"))
                .isInstanceOf(SqlGuardException.class)
                .hasMessageContaining("白名单");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM anchor",
            "UPDATE anchor SET nickname = 'x'",
            "INSERT INTO anchor(id) VALUES (1)",
            "DROP TABLE anchor",
            "ALTER TABLE anchor ADD COLUMN x INT",
            "TRUNCATE TABLE anchor"
    })
    void shouldRejectDmlAndDdl(String sql) {
        assertThatThrownBy(() -> guard().validate(sql))
                .isInstanceOf(SqlGuardException.class)
                .hasMessageContaining("SELECT");
    }

    @Test
    void shouldRejectMultipleStatements() {
        assertThatThrownBy(() -> guard().validate("SELECT 1; SELECT 2"))
                .isInstanceOf(SqlGuardException.class)
                .hasMessageContaining("单条");
    }

    @Test
    void shouldRejectSelectIntoOutfile() {
        assertThatThrownBy(() -> guard().validate(
                "SELECT * FROM anchor INTO OUTFILE '/tmp/anchor.csv'"))
                .isInstanceOf(SqlGuardException.class)
                .hasMessageContaining("OUTFILE");
    }

    @Test
    void shouldRejectForUpdate() {
        assertThatThrownBy(() -> guard().validate("SELECT * FROM anchor FOR UPDATE"))
                .isInstanceOf(SqlGuardException.class)
                .hasMessageContaining("FOR UPDATE");
    }

    @Test
    void shouldRejectEmptySql() {
        assertThatThrownBy(() -> guard().validate("  "))
                .isInstanceOf(SqlGuardException.class);
    }
}
