package com.example.text2sql.connector;

import java.util.ArrayList;
import java.util.List;

import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.create.table.CreateTable;

/**
 * 尽力而为的 DDL 解析器：从建表语句中提取表名、字段、类型、注释、主键。
 *
 * <p>用于"使用方提供 DDL 文件"的场景（无法直连库时）。非 CREATE TABLE 语句
 * （USE / CREATE DATABASE / 索引语句等）会被跳过；解析失败的语句不影响其余部分。</p>
 */
public class DdlParser {

    /** 解析一段可能包含多条语句的 DDL 脚本。 */
    public SchemaInfo parse(String ddlScript) {
        List<SchemaInfo.TableInfo> tables = new ArrayList<>();
        for (String stmt : splitStatements(ddlScript)) {
            CreateTable createTable = asCreateTable(stmt);
            if (createTable != null) {
                tables.add(toTableInfo(createTable));
            }
        }
        return new SchemaInfo(tables);
    }

    private List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        for (String s : script.split(";")) {
            if (!s.isBlank()) {
                statements.add(s.trim());
            }
        }
        return statements;
    }

    private CreateTable asCreateTable(String statement) {
        try {
            Statement parsed = CCJSqlParserUtil.parse(statement);
            if (parsed instanceof CreateTable createTable) {
                return createTable;
            }
        } catch (Exception ignored) {
            // 跳过无法解析的语句（USE / CREATE DATABASE 等）
        }
        return null;
    }

    private SchemaInfo.TableInfo toTableInfo(CreateTable createTable) {
        List<SchemaInfo.Column> columns = new ArrayList<>();
        if (createTable.getColumnDefinitions() != null) {
            createTable.getColumnDefinitions().forEach(def -> {
                List<String> specs = def.getColumnSpecs() != null ? def.getColumnSpecs() : List.<String>of();
                columns.add(new SchemaInfo.Column(
                        def.getColumnName(),
                        def.getColDataType() == null ? "" : normalizeType(def.getColDataType().toString()),
                        findComment(specs),
                        isPrimaryKey(specs)));
            });
        }
        return new SchemaInfo.TableInfo(
                createTable.getTable().getName(),
                findTableComment(createTable),
                columns);
    }

    /** 归一化类型输出：JSqlParser 会渲染成 "DECIMAL (12, 2)"，统一为 "DECIMAL(12,2)"。 */
    private String normalizeType(String type) {
        return type.replace(" (", "(").replace(", ", ",");
    }

    private String findComment(List<String> specs) {
        return findValueAfterKeyword(specs, "COMMENT");
    }

    private boolean isPrimaryKey(List<String> specs) {
        for (int i = 0; i < specs.size() - 1; i++) {
            if ("PRIMARY".equalsIgnoreCase(specs.get(i)) && "KEY".equalsIgnoreCase(specs.get(i + 1))) {
                return true;
            }
        }
        return false;
    }

    private String findTableComment(CreateTable createTable) {
        List<String> options = createTable.getTableOptionsStrings();
        return options == null ? "" : findValueAfterKeyword(options, "COMMENT");
    }

    /** 在 token 列表中找 keyword 之后的值（容忍 "=" 分隔），并剥掉包裹的引号。 */
    private String findValueAfterKeyword(List<String> tokens, String keyword) {
        for (int i = 0; i < tokens.size() - 1; i++) {
            if (keyword.equalsIgnoreCase(tokens.get(i))) {
                String value = tokens.get(i + 1);
                if ("=".equals(value) && i + 2 < tokens.size()) {
                    value = tokens.get(i + 2);
                }
                return unquote(value);
            }
        }
        return "";
    }

    private String unquote(String value) {
        if (value == null) {
            return "";
        }
        String v = value.trim();
        if (v.length() >= 2) {
            char first = v.charAt(0);
            char last = v.charAt(v.length() - 1);
            if ((first == '\'' && last == '\'') || (first == '`' && last == '`') || (first == '"' && last == '"')) {
                return v.substring(1, v.length() - 1);
            }
        }
        return v;
    }
}
