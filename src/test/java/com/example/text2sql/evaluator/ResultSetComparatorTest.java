package com.example.text2sql.evaluator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.text2sql.connector.QueryResult;

import org.junit.jupiter.api.Test;

class ResultSetComparatorTest {

    private final ResultSetComparator comparator = new ResultSetComparator();

    @Test
    void shouldMatchSameResultInSameOrder() {
        QueryResult expected = result(List.of("anchor_id", "total_gmv"),
                row("anchor_id", 1L, "total_gmv", new BigDecimal("50000.00")),
                row("anchor_id", 3L, "total_gmv", new BigDecimal("40000.00")));
        QueryResult actual = result(List.of("anchor_id", "total_gmv"),
                row("anchor_id", 1L, "total_gmv", new BigDecimal("50000")),
                row("anchor_id", 3L, "total_gmv", new BigDecimal("40000")));

        ResultSetComparator.ComparisonResult comparison = comparator.compare(expected, actual, true);

        assertThat(comparison.match()).isTrue();
        assertThat(comparison.reason()).isEqualTo("结果一致");
    }

    @Test
    void shouldIgnoreColumnOrder() {
        QueryResult expected = result(List.of("anchor_id", "total_gmv"),
                row("anchor_id", 1L, "total_gmv", 50000));
        QueryResult actual = result(List.of("total_gmv", "anchor_id"),
                row("total_gmv", 50000, "anchor_id", 1L));

        assertThat(comparator.compare(expected, actual, true).match()).isTrue();
    }

    @Test
    void shouldTolerateAliasDifference() {
        QueryResult expected = result(List.of("anchor_id", "total_gmv"),
                row("anchor_id", 1L, "total_gmv", 50000));
        QueryResult actual = result(List.of("id", "gmv"),
                row("id", 1L, "gmv", 50000));

        assertThat(comparator.compare(expected, actual, true).match()).isTrue();
    }

    @Test
    void shouldRespectRowOrderWhenSensitive() {
        QueryResult expected = result(List.of("id"), row("id", 1L), row("id", 2L));
        QueryResult actual = result(List.of("id"), row("id", 2L), row("id", 1L));

        ResultSetComparator.ComparisonResult comparison = comparator.compare(expected, actual, true);
        assertThat(comparison.match()).isFalse();
        assertThat(comparison.reason()).contains("顺序不同");

        assertThat(comparator.compare(expected, actual, false).match()).isTrue();
    }

    @Test
    void shouldReportRowCountDifference() {
        QueryResult expected = result(List.of("id"), row("id", 1L), row("id", 2L));
        QueryResult actual = result(List.of("id"), row("id", 1L));

        ResultSetComparator.ComparisonResult comparison = comparator.compare(expected, actual, false);

        assertThat(comparison.match()).isFalse();
        assertThat(comparison.reason()).contains("行数不同");
        assertThat(comparison.missingRows()).isNotEmpty();
    }

    @Test
    void shouldDistinguishNullFromZero() {
        QueryResult expected = result(List.of("id"), row("id", (Object) null));
        QueryResult actual = result(List.of("id"), row("id", 0));

        assertThat(comparator.compare(expected, actual, false).match()).isFalse();
    }

    @Test
    void shouldMatchEmptyResults() {
        QueryResult expected = result(List.of());
        QueryResult actual = result(List.of());

        assertThat(comparator.compare(expected, actual, true).match()).isTrue();
    }

    @SafeVarargs
    private static QueryResult result(List<String> columns, Map<String, Object>... rows) {
        return new QueryResult(columns, List.of(rows), 0);
    }

    private static Map<String, Object> row(Object... values) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) {
            map.put((String) values[i], values[i + 1]);
        }
        return map;
    }
}
