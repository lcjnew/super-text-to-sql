package com.example.text2sql.api;

import java.util.List;
import java.util.Map;

/**
 * 问答响应。
 *
 * @param sql      最终执行 SQL
 * @param columns  结果列名
 * @param rows     结果行
 * @param repaired 是否经过自修复
 */
public record AskResponse(String sql, List<String> columns,
                          List<Map<String, Object>> rows, boolean repaired) {
}
