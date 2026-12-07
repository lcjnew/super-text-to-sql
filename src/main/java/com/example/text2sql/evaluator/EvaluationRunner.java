package com.example.text2sql.evaluator;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.example.text2sql.connector.QueryResult;
import com.example.text2sql.correction.PipelineResult;
import com.example.text2sql.correction.PipelineTrace;
import com.example.text2sql.correction.Text2SqlException;
import com.example.text2sql.correction.Text2SqlPipeline;
import com.example.text2sql.executor.SqlExecutor;
import com.example.text2sql.generator.SqlGenerationException;

import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.Select;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 评测 Runner：逐条执行黄金 SQL 与主链路，产出 {@link EvaluationReport}。
 *
 * <p>顺序执行，避免并发压垮模型与数据库。黄金 SQL 执行失败会被标记为评测集/数据问题，
 * 而不是模型失败。结果以黄金 SQL 的实时执行结果为准，{@code expected_result_rows} 仅作提示。</p>
 */
@Component
public class EvaluationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvaluationRunner.class);
    private static final Pattern ORDER_BY = Pattern.compile("(?i)\\border\\s+by\\b");

    private final GoldenSetLoader loader;
    private final Text2SqlPipeline pipeline;
    private final SqlExecutor executor;
    private final ResultSetComparator comparator;

    public EvaluationRunner(GoldenSetLoader loader,
                            Text2SqlPipeline pipeline,
                            SqlExecutor executor,
                            ResultSetComparator comparator) {
        this.loader = loader;
        this.pipeline = pipeline;
        this.executor = executor;
        this.comparator = comparator;
    }

    /**
     * 执行评测。
     *
     * @param ids  只跑指定用例 id；为空表示不过滤
     * @param tags 只跑命中任一 tag 的用例；为空表示不过滤
     */
    public EvaluationReport run(List<String> ids, List<String> tags) {
        Instant startedAt = Instant.now();
        long start = System.currentTimeMillis();

        List<GoldenCase> cases = filter(loader.load(), ids, tags);
        List<EvaluationReport.CaseResult> results = new ArrayList<>(cases.size());
        for (GoldenCase goldenCase : cases) {
            results.add(evaluate(goldenCase));
        }

        long elapsed = System.currentTimeMillis() - start;
        int total = results.size();
        int passed = (int) results.stream().filter(EvaluationReport.CaseResult::passed).count();
        int exactMatchCount = (int) results.stream().filter(EvaluationReport.CaseResult::exactMatch).count();
        int syntaxPassCount = (int) results.stream().filter(EvaluationReport.CaseResult::syntaxPass).count();
        int repairAttempted = (int) results.stream().filter(EvaluationReport.CaseResult::repaired).count();
        int repairSuccess = (int) results.stream()
                .filter(result -> result.repaired() && result.passed())
                .count();

        log.info("评测完成：{}/{} 通过，execution accuracy {}%，耗时 {}ms",
                passed, total, percent(passed, total), elapsed);

        return new EvaluationReport(
                startedAt,
                elapsed,
                total,
                passed,
                ratio(passed, total),
                exactMatchCount,
                ratio(exactMatchCount, total),
                syntaxPassCount,
                ratio(syntaxPassCount, total),
                repairAttempted,
                repairSuccess,
                ratio(repairSuccess, repairAttempted),
                tagStats(results),
                results);
    }

    private EvaluationReport.CaseResult evaluate(GoldenCase goldenCase) {
        long start = System.currentTimeMillis();
        QueryResult goldenResult;
        try {
            goldenResult = executor.execute(goldenCase.goldenSql());
        } catch (RuntimeException e) {
            log.warn("黄金用例 {} 执行失败：{}", goldenCase.id(), e.getMessage());
            return failed(goldenCase, null, 0, 0, false, false, 0,
                    "黄金 SQL 执行失败（评测集/数据问题）: " + message(e), start);
        }

        boolean orderSensitive = hasOrderBy(goldenCase.goldenSql());
        try {
            PipelineResult result = pipeline.ask(goldenCase.question());
            ResultSetComparator.ComparisonResult comparison =
                    comparator.compare(goldenResult, result.result(), orderSensitive);
            PipelineTrace trace = result.trace();
            boolean syntaxPass = trace == null || trace.firstGuardPassed();
            int repairRounds = trace == null ? (result.repaired() ? 1 : 0) : trace.repairRounds();
            String modelSql = trace == null || trace.initialSql() == null
                    ? result.sql()
                    : trace.initialSql();
            return new EvaluationReport.CaseResult(
                    goldenCase.id(),
                    goldenCase.question(),
                    goldenCase.tags(),
                    goldenCase.goldenSql(),
                    result.sql(),
                    comparison.match(),
                    exactMatch(modelSql, goldenCase.goldenSql()),
                    syntaxPass,
                    result.repaired(),
                    repairRounds,
                    goldenResult.rowCount(),
                    result.result().rowCount(),
                    System.currentTimeMillis() - start,
                    comparison.match() ? null : comparison.reason(),
                    comparison.missingRows(),
                    comparison.extraRows());
        } catch (Text2SqlException e) {
            PipelineTrace trace = e.trace();
            return failed(goldenCase, e.sql(), goldenResult.rowCount(), 0,
                    trace != null && trace.repaired(),
                    trace != null && trace.firstGuardPassed(),
                    trace == null ? 0 : trace.repairRounds(),
                    e.getMessage(), start);
        } catch (SqlGenerationException e) {
            return failed(goldenCase, null, goldenResult.rowCount(), 0, false, false, 0,
                    "SQL 生成失败: " + e.getMessage(), start);
        } catch (RuntimeException e) {
            return failed(goldenCase, null, goldenResult.rowCount(), 0, false, false, 0,
                    "评测执行异常: " + message(e), start);
        }
    }

    private EvaluationReport.CaseResult failed(GoldenCase goldenCase, String generatedSql,
                                               int goldenRows, int actualRows,
                                               boolean repaired, boolean syntaxPass,
                                               int repairRounds, String reason, long start) {
        return new EvaluationReport.CaseResult(
                goldenCase.id(),
                goldenCase.question(),
                goldenCase.tags(),
                goldenCase.goldenSql(),
                generatedSql,
                false,
                false,
                syntaxPass,
                repaired,
                repairRounds,
                goldenRows,
                actualRows,
                System.currentTimeMillis() - start,
                reason,
                List.of(),
                List.of());
    }

    private List<GoldenCase> filter(List<GoldenCase> all, List<String> ids, List<String> tags) {
        Set<String> idFilter = clean(ids);
        Set<String> tagFilter = clean(tags);
        return all.stream()
                .filter(goldenCase -> idFilter.isEmpty() || idFilter.contains(goldenCase.id()))
                .filter(goldenCase -> tagFilter.isEmpty()
                        || goldenCase.tags().stream().anyMatch(tagFilter::contains))
                .toList();
    }

    private static Set<String> clean(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                result.add(value.strip());
            }
        }
        return result;
    }

    private static List<EvaluationReport.TagStat> tagStats(List<EvaluationReport.CaseResult> results) {
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (EvaluationReport.CaseResult result : results) {
            for (String tag : result.tags()) {
                int[] pair = counts.computeIfAbsent(tag, key -> new int[2]);
                pair[0]++;
                if (result.passed()) {
                    pair[1]++;
                }
            }
        }
        return counts.entrySet().stream()
                .map(entry -> new EvaluationReport.TagStat(
                        entry.getKey(), entry.getValue()[0], entry.getValue()[1],
                        ratio(entry.getValue()[1], entry.getValue()[0])))
                .toList();
    }

    private static boolean hasOrderBy(String sql) {
        try {
            Statement statement = CCJSqlParserUtil.parse(sql);
            if (statement instanceof Select select) {
                return select.getOrderByElements() != null && !select.getOrderByElements().isEmpty();
            }
        } catch (Exception ignored) {
            // 解析失败时退回正则，保证评测不因单个用例的解析问题中断
        }
        return ORDER_BY.matcher(sql).find();
    }

    private static boolean exactMatch(String generatedSql, String goldenSql) {
        return generatedSql != null && !generatedSql.isBlank()
                && normalizeSql(generatedSql).equals(normalizeSql(goldenSql));
    }

    private static String normalizeSql(String sql) {
        String normalized = sql == null ? "" : sql.strip();
        if (normalized.isEmpty()) {
            return "";
        }
        try {
            Statement statement = CCJSqlParserUtil.parse(normalized.endsWith(";")
                    ? normalized.substring(0, normalized.length() - 1)
                    : normalized);
            normalized = statement.toString();
        } catch (Exception ignored) {
            // 解析失败时使用原始文本归一
        }
        return normalized.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
    }

    private static String message(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static double ratio(int numerator, int denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }

    private static String percent(int numerator, int denominator) {
        return String.format(Locale.ROOT, "%.2f", ratio(numerator, denominator) * 100);
    }
}
