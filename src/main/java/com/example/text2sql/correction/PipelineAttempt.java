package com.example.text2sql.correction;

/**
 * 主链路中一次 SQL 尝试的执行轨迹（首次生成或某一轮修复）。
 *
 * @param round       轮次，0 表示首次生成，1..N 表示第 N 轮修复
 * @param sql         本轮参与校验/执行的 SQL
 * @param guardPassed 是否通过 {@code SqlGuard}
 * @param executed    是否成功执行并拿到结果
 * @param error       校验/执行失败原因；成功时为 null
 */
public record PipelineAttempt(int round, String sql, boolean guardPassed,
                              boolean executed, String error) {
}
