package com.example.text2sql.evaluator;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import com.example.text2sql.connector.QueryResult;

import org.springframework.stereotype.Component;

/**
 * 比较黄金 SQL 与生成 SQL 的执行结果，支撑 execution accuracy。
 *
 * <p>比较口径：</p>
 * <ol>
 *   <li>列顺序不敏感：先按列名对齐；列名集合不一致时，退化为行内值排序比较，容忍别名差异。</li>
 *   <li>行顺序：调用方根据黄金 SQL 是否含 ORDER BY 决定；含 ORDER BY 时按顺序比较，否则按行多重集比较。</li>
 *   <li>数值：统一转 BigDecimal 去尾零比较，容忍 30000 与 30000.00。</li>
 *   <li>NULL 与空字符串、数字 0 严格区分。</li>
 * </ol>
 */
@Component
public class ResultSetComparator {

    private static final String NULL_TOKEN = "\u0000NULL";
    private static final String VALUE_SEPARATOR = "\u001F";
    private static final int MAX_SAMPLE_ROWS = 3;

    public ComparisonResult compare(QueryResult expected, QueryResult actual, boolean orderSensitive) {
        List<String> expectedColumns = expected == null ? List.of() : expected.columns();
        List<String> actualColumns = actual == null ? List.of() : actual.columns();
        List<Map<String, Object>> expectedRows = expected == null ? List.of() : expected.rows();
        List<Map<String, Object>> actualRows = actual == null ? List.of() : actual.rows();

        boolean columnsAligned = sameColumnNames(expectedColumns, actualColumns);
        List<String> expectedKeys = canonicalRows(expectedColumns, expectedRows, !columnsAligned);
        List<String> actualKeys = canonicalRows(actualColumns, actualRows, !columnsAligned);

        if (expectedRows.size() != actualRows.size()) {
            return mismatch("行数不同：期望 " + expectedRows.size() + " 行，实际 " + actualRows.size() + " 行",
                    expectedRows.size(), actualRows.size(), expectedKeys, actualKeys);
        }

        if (orderSensitive) {
            if (expectedKeys.equals(actualKeys)) {
                return match(expectedRows.size(), actualRows.size());
            }
            List<String> missing = difference(expectedKeys, actualKeys);
            List<String> extra = difference(actualKeys, expectedKeys);
            String reason = missing.isEmpty() && extra.isEmpty()
                    ? "行内容一致但顺序不同"
                    : "结果行内容不同";
            if (!columnsAligned) {
                reason += "（列名不一致，已按行内值比较）";
            }
            return new ComparisonResult(false, reason, expectedRows.size(), actualRows.size(),
                    sample(expectedKeys, missing), sample(actualKeys, extra));
        }

        List<String> sortedExpected = new ArrayList<>(expectedKeys);
        List<String> sortedActual = new ArrayList<>(actualKeys);
        Collections.sort(sortedExpected);
        Collections.sort(sortedActual);
        if (sortedExpected.equals(sortedActual)) {
            return match(expectedRows.size(), actualRows.size());
        }
        List<String> missing = difference(sortedExpected, sortedActual);
        List<String> extra = difference(sortedActual, sortedExpected);
        String reason = "结果行内容不同";
        if (!columnsAligned) {
            reason += "（列名不一致，已按行内值比较）";
        }
        return new ComparisonResult(false, reason, expectedRows.size(), actualRows.size(),
                sample(sortedExpected, missing), sample(sortedActual, extra));
    }

    private ComparisonResult match(int expectedRows, int actualRows) {
        return new ComparisonResult(true, "结果一致", expectedRows, actualRows, List.of(), List.of());
    }

    private ComparisonResult mismatch(String reason, int expectedRows, int actualRows,
                                      List<String> expectedKeys, List<String> actualKeys) {
        List<String> missing = difference(expectedKeys, actualKeys);
        List<String> extra = difference(actualKeys, expectedKeys);
        return new ComparisonResult(false, reason, expectedRows, actualRows,
                sample(expectedKeys, missing), sample(actualKeys, extra));
    }

    /**
     * 把结果行转成可比较的字符串 key。
     *
     * @param valueOnly true 表示忽略列名，仅按行内值排序（用于别名/列名不一致的降级比较）
     */
    private List<String> canonicalRows(List<String> columns, List<Map<String, Object>> rows, boolean valueOnly) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> orderedColumns = columns.stream()
                .sorted((a, b) -> normalizeColumn(a).compareTo(normalizeColumn(b)))
                .toList();

        List<String> keys = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Map<String, Object> safeRow = row == null ? Map.of() : row;
            List<String> values = new ArrayList<>(orderedColumns.size());
            for (String column : orderedColumns) {
                values.add(normalizeValue(safeRow.get(column)));
            }
            if (valueOnly) {
                values.sort(String::compareTo);
            }
            keys.add(String.join(VALUE_SEPARATOR, values));
        }
        return keys;
    }

    private boolean sameColumnNames(List<String> expected, List<String> actual) {
        if (expected.size() != actual.size()) {
            return false;
        }
        List<String> left = expected.stream().map(ResultSetComparator::normalizeColumn).sorted().toList();
        List<String> right = actual.stream().map(ResultSetComparator::normalizeColumn).sorted().toList();
        return left.equals(right);
    }

    private static String normalizeColumn(String column) {
        return column == null ? "" : column.strip().toLowerCase(Locale.ROOT);
    }

    /** 值归一：数值去尾零，NULL 单独标记，时间/日期转 ISO 字符串。 */
    private static String normalizeValue(Object value) {
        if (value == null) {
            return NULL_TOKEN;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.stripTrailingZeros().toPlainString();
        }
        if (value instanceof BigInteger integer) {
            return integer.toString();
        }
        if (value instanceof Byte || value instanceof Short
                || value instanceof Integer || value instanceof Long) {
            return BigDecimal.valueOf(((Number) value).longValue()).stripTrailingZeros().toPlainString();
        }
        if (value instanceof Float floatValue) {
            return normalizeFloating(floatValue.doubleValue());
        }
        if (value instanceof Double doubleValue) {
            return normalizeFloating(doubleValue);
        }
        if (value instanceof Number number) {
            try {
                return new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException e) {
                return number.toString();
            }
        }
        if (value instanceof Boolean bool) {
            return bool.toString();
        }
        if (value instanceof byte[] bytes) {
            return Base64.getEncoder().encodeToString(bytes);
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof java.sql.Time time) {
            return time.toLocalTime().toString();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toString();
        }
        if (value instanceof TemporalAccessor) {
            return value.toString();
        }
        return value.toString().strip();
    }

    private static String normalizeFloating(double value) {
        if (!Double.isFinite(value)) {
            return Double.toString(value);
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /** 多重集差：返回 left 中比 right 多出来的元素（保留重复次数）。 */
    private static List<String> difference(List<String> left, List<String> right) {
        Map<String, Long> counts = right.stream()
                .collect(Collectors.groupingBy(value -> value, LinkedHashMap::new, Collectors.counting()));
        List<String> diff = new ArrayList<>();
        for (String value : left) {
            long count = counts.getOrDefault(value, 0L);
            if (count <= 0) {
                diff.add(value);
            } else {
                counts.put(value, count - 1);
            }
        }
        return diff;
    }

    private static List<String> sample(List<String> rows, List<String> candidates) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            String readable = rows.stream()
                    .filter(row -> row.equals(candidate))
                    .findFirst()
                    .orElse(candidate);
            result.add(readable.replace(VALUE_SEPARATOR, " | ").replace(NULL_TOKEN, "NULL"));
            if (result.size() >= MAX_SAMPLE_ROWS) {
                break;
            }
        }
        return result;
    }

    /**
     * 结果比较结论。
     *
     * @param match        是否一致
     * @param reason       不一致原因；一致时为“结果一致”
     * @param expectedRows 期望行数
     * @param actualRows   实际行数
     * @param missingRows  期望有、实际缺的样例行
     * @param extraRows    实际多出的样例行
     */
    public record ComparisonResult(boolean match, String reason, int expectedRows, int actualRows,
                                   List<String> missingRows, List<String> extraRows) {

        public ComparisonResult {
            missingRows = missingRows == null ? List.of() : List.copyOf(missingRows);
            extraRows = extraRows == null ? List.of() : List.copyOf(extraRows);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof ComparisonResult other)) {
                return false;
            }
            return match == other.match
                    && expectedRows == other.expectedRows
                    && actualRows == other.actualRows
                    && Objects.equals(reason, other.reason);
        }

        @Override
        public int hashCode() {
            return Objects.hash(match, reason, expectedRows, actualRows);
        }
    }
}
