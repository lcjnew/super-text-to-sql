package com.example.text2sql.correction;

import com.example.text2sql.connector.QueryResult;

/**
 * 主链路执行结果。
 *
 * @param sql      最终通过校验并执行的 SQL（已强制 LIMIT）
 * @param result   查询结果
 * @param repaired 是否发生过至少一轮自修复
 * @param trace    执行轨迹（首次 SQL、每轮尝试、耗时）
 */
public record PipelineResult(String sql, QueryResult result, boolean repaired, PipelineTrace trace) {
}
