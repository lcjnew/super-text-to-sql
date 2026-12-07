package com.example.text2sql.correction;

import java.util.List;

/**
 * 一次问答的完整执行轨迹，用于评测指标（语法通过率、修复轮数）与问题排查。
 *
 * @param question     用户问题
 * @param initialSql   首次生成的 SQL（修复前）
 * @param attempts     每轮尝试记录，按时间顺序
 * @param elapsedMillis 总耗时
 */
public record PipelineTrace(String question, String initialSql,
                            List<PipelineAttempt> attempts, long elapsedMillis) {

    public PipelineTrace {
        attempts = attempts == null ? List.of() : List.copyOf(attempts);
    }

    /** 修复轮数（首次生成之外的重写次数）。 */
    public int repairRounds() {
        return Math.max(0, attempts.size() - 1);
    }

    /** 是否发生过至少一轮修复。 */
    public boolean repaired() {
        return repairRounds() > 0;
    }

    /** 首次生成 SQL 是否通过校验；没有尝试记录时为 false。 */
    public boolean firstGuardPassed() {
        return !attempts.isEmpty() && attempts.get(0).guardPassed();
    }
}
