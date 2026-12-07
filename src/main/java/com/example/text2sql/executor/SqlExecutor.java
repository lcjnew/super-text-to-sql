package com.example.text2sql.executor;

import java.sql.ResultSetMetaData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.QueryResult;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;

/**
 * 只读执行 SQL，返回列名 + 行数据。
 *
 * <p>三层保护：Guard 已强制 LIMIT；这里再用 {@code PreparedStatement.setMaxRows} 限制驱动返回行数，
 * 并用 {@code setQueryTimeout} 控制执行时间。数据库账号本身也应配置为只读。</p>
 *
 * <p>空结果也会返回列名（通过 ResultSetMetaData 读取），便于评测器比较结果集结构。</p>
 */
@Component
public class SqlExecutor {

    private final JdbcTemplate jdbcTemplate;
    private final Text2SqlProperties properties;

    public SqlExecutor(JdbcTemplate jdbcTemplate, Text2SqlProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    public QueryResult execute(String sql) {
        int maxRows = properties.guard().maxRows();
        int timeoutSeconds = properties.guard().queryTimeoutSeconds();
        long start = System.currentTimeMillis();

        try {
            QueryResult result = jdbcTemplate.query(
                    (PreparedStatementCreator) connection -> {
                        var statement = connection.prepareStatement(sql);
                        statement.setQueryTimeout(timeoutSeconds);
                        statement.setMaxRows(maxRows);
                        statement.setFetchSize(Math.max(1, Math.min(maxRows, 500)));
                        return statement;
                    },
                    (ResultSetExtractor<QueryResult>) resultSet -> {
                        List<String> columns = new ArrayList<>();
                        readColumns(resultSet.getMetaData(), columns);

                        List<Map<String, Object>> rows = new ArrayList<>();
                        while (resultSet.next() && rows.size() < maxRows) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            for (int i = 0; i < columns.size(); i++) {
                                row.put(columns.get(i), resultSet.getObject(i + 1));
                            }
                            rows.add(row);
                        }
                        return new QueryResult(List.copyOf(columns), List.copyOf(rows),
                                System.currentTimeMillis() - start);
                    });
            return result == null
                    ? new QueryResult(List.of(), List.of(), System.currentTimeMillis() - start)
                    : result;
        } catch (DataAccessException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            throw new SqlExecutionException("SQL 执行失败: " + cause, e);
        }
    }

    private void readColumns(ResultSetMetaData metaData, List<String> columns) throws java.sql.SQLException {
        Map<String, Integer> seen = new HashMap<>();
        for (int i = 1; i <= metaData.getColumnCount(); i++) {
            String label = metaData.getColumnLabel(i);
            if (label == null || label.isBlank()) {
                label = metaData.getColumnName(i);
            }
            int count = seen.merge(label, 1, Integer::sum);
            columns.add(count == 1 ? label : label + "_" + count);
        }
    }
}
