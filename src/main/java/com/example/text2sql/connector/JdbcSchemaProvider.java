package com.example.text2sql.connector;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 默认实现（方式 A）：通过 JDBC 从 information_schema 自动抽取 Schema。
 *
 * <p>要求：只读账号；MySQL URL 建议加 {@code useInformationSchema=true}（本实现直接查
 * information_schema 表，不受该参数影响）。表结构不常变，调用方应自行缓存结果。</p>
 */
public class JdbcSchemaProvider implements SchemaProvider {

    private final JdbcTemplate jdbcTemplate;

    public JdbcSchemaProvider(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public SchemaInfo load() {
        Map<String, String> tableComments = jdbcTemplate.query(
                "SELECT TABLE_NAME, TABLE_COMMENT FROM information_schema.TABLES "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_TYPE = 'BASE TABLE'",
                (rs, i) -> Map.entry(rs.getString(1), rs.getString(2)))
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> nz(e.getValue())));

        Map<String, List<SchemaInfo.Column>> columnsByTable = jdbcTemplate.query(
                "SELECT TABLE_NAME, COLUMN_NAME, COLUMN_TYPE, COLUMN_COMMENT, COLUMN_KEY "
                        + "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() "
                        + "ORDER BY TABLE_NAME, ORDINAL_POSITION",
                (rs, i) -> new ColumnRow(
                        rs.getString(1),
                        new SchemaInfo.Column(
                                rs.getString(2),
                                rs.getString(3),
                                nz(rs.getString(4)),
                                "PRI".equals(rs.getString(5)))))
                .stream()
                .collect(Collectors.groupingBy(
                        ColumnRow::table,
                        Collectors.mapping(ColumnRow::column, Collectors.toList())));

        List<SchemaInfo.TableInfo> tables = tableComments.keySet().stream()
                .sorted()
                .map(name -> new SchemaInfo.TableInfo(
                        name,
                        tableComments.get(name),
                        columnsByTable.getOrDefault(name, List.of())))
                .toList();

        return new SchemaInfo(tables);
    }

    private record ColumnRow(String table, SchemaInfo.Column column) {
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
