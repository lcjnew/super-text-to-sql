package com.example.text2sql.connector;

import java.util.List;
import java.util.Map;

/**
 * SQL 执行的结构化结果。
 *
 * @param columns       结果列名（保证顺序）
 * @param rows          结果行，key 为列名
 * @param elapsedMillis 执行耗时（毫秒）
 */
public record QueryResult(List<String> columns, List<Map<String, Object>> rows, long elapsedMillis) {

    public int rowCount() {
        return rows.size();
    }
}
