package com.example.text2sql.evaluator;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 一次评测的汇总报告。
 *
 * @param startedAt          开始时间
 * @param elapsedMillis      总耗时
 * @param total              用例总数
 * @param passed             通过数（execution accuracy）
 * @param executionAccuracy  主指标：execution accuracy
 * @param exactMatchCount    exact match 数
 * @param exactMatchRate     exact match 比例
 * @param syntaxPassCount    首次生成 SQL 通过 Guard 的用例数
 * @param syntaxPassRate     语法通过率
 * @param repairAttempted    触发过自修复的用例数
 * @param repairSuccess      自修复后结果正确的用例数
 * @param repairSuccessRate  自修复成功率
 * @param tagStats           分 tag 统计
 * @param cases              每条用例明细
 */
public record EvaluationReport(
        Instant startedAt,
        long elapsedMillis,
        int total,
        int passed,
        double executionAccuracy,
        int exactMatchCount,
        double exactMatchRate,
        int syntaxPassCount,
        double syntaxPassRate,
        int repairAttempted,
        int repairSuccess,
        double repairSuccessRate,
        List<TagStat> tagStats,
        List<CaseResult> cases) {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    public EvaluationReport {
        tagStats = tagStats == null ? List.of() : List.copyOf(tagStats);
        cases = cases == null ? List.of() : List.copyOf(cases);
    }

    /** 分 tag 准确率。 */
    public record TagStat(String tag, int total, int passed, double accuracy) {
    }

    /**
     * 单条用例的评测明细。
     *
     * @param id            用例 id
     * @param question      用户问题
     * @param tags          能力标签
     * @param goldenSql     黄金 SQL
     * @param generatedSql  生成并最终执行的 SQL；失败时可能为最后一次尝试的 SQL
     * @param passed        结果集是否一致
     * @param exactMatch    SQL 规范化后是否完全一致
     * @param syntaxPass    首次生成 SQL 是否通过 Guard
     * @param repaired      是否经过自修复
     * @param repairRounds  修复轮数
     * @param goldenRows    黄金 SQL 结果行数
     * @param actualRows    主链路结果行数
     * @param elapsedMillis 本条耗时
     * @param failureReason 失败原因；成功时为 null
     * @param missingRows   缺失样例行
     * @param extraRows     多出样例行
     */
    public record CaseResult(
            String id,
            String question,
            List<String> tags,
            String goldenSql,
            String generatedSql,
            boolean passed,
            boolean exactMatch,
            boolean syntaxPass,
            boolean repaired,
            int repairRounds,
            int goldenRows,
            int actualRows,
            long elapsedMillis,
            String failureReason,
            List<String> missingRows,
            List<String> extraRows) {

        public CaseResult {
            tags = tags == null ? List.of() : List.copyOf(tags);
            missingRows = missingRows == null ? List.of() : List.copyOf(missingRows);
            extraRows = extraRows == null ? List.of() : List.copyOf(extraRows);
        }
    }

    /** 生成可直接贴入周报/PR 的 Markdown 报告。 */
    public String toMarkdown() {
        StringBuilder md = new StringBuilder();
        md.append("# Text-to-SQL 评测报告\n\n");
        md.append("- 开始时间：").append(startedAt == null ? "-" : TIME_FORMAT.format(startedAt)).append('\n');
        md.append("- 总耗时：").append(elapsedMillis).append(" ms\n");
        md.append("- 用例数：").append(total).append("，通过：").append(passed).append('\n');
        md.append("- **Execution Accuracy：").append(percent(executionAccuracy)).append("**\n");
        md.append("- Exact Match：").append(percent(exactMatchRate))
                .append("（").append(exactMatchCount).append('/').append(total).append("）\n");
        md.append("- 语法通过率：").append(percent(syntaxPassRate))
                .append("（").append(syntaxPassCount).append('/').append(total).append("）\n");
        md.append("- 自修复：触发 ").append(repairAttempted)
                .append(" 条，成功 ").append(repairSuccess).append(" 条，成功率 ")
                .append(percent(repairSuccessRate)).append("\n\n");

        md.append("## 分 tag 准确率\n\n");
        if (tagStats.isEmpty()) {
            md.append("（无）\n\n");
        } else {
            md.append("| tag | 用例数 | 通过 | 准确率 |\n");
            md.append("|---|---:|---:|---:|\n");
            for (TagStat stat : tagStats) {
                md.append("| ").append(escape(stat.tag())).append(" | ").append(stat.total())
                        .append(" | ").append(stat.passed())
                        .append(" | ").append(percent(stat.accuracy())).append(" |\n");
            }
            md.append('\n');
        }

        List<CaseResult> failed = cases.stream().filter(c -> !c.passed()).toList();
        md.append("## 失败用例\n\n");
        if (failed.isEmpty()) {
            md.append("（无）\n");
            return md.toString();
        }
        md.append("| id | 问题 | 失败原因 | 黄金/实际行数 |\n");
        md.append("|---|---|---|---|\n");
        for (CaseResult result : failed) {
            md.append("| ").append(escape(result.id()))
                    .append(" | ").append(escape(result.question()))
                    .append(" | ").append(escape(result.failureReason()))
                    .append(" | ").append(result.goldenRows()).append('/').append(result.actualRows())
                    .append(" |\n");
        }
        return md.toString();
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value * 100);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("|", "\\|").replace("\n", " ").replace("\r", " ");
    }
}
