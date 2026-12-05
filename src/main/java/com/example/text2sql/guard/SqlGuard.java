package com.example.text2sql.guard;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.example.text2sql.config.Text2SqlProperties;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Limit;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.Values;
import net.sf.jsqlparser.statement.select.WithItem;
import net.sf.jsqlparser.util.TablesNamesFinder;

import org.springframework.stereotype.Component;

/**
 * SQL 安全校验（基于 JSqlParser AST，而非字符串匹配）。
 *
 * <p>规则：</p>
 * <ol>
 *   <li>只允许单条 {@code SELECT} / {@code WITH ... SELECT} / {@code UNION}</li>
 *   <li>禁止 DML / DDL / 多语句 / {@code SELECT ... FOR UPDATE} / {@code INTO OUTFILE}</li>
 *   <li>强制追加或收紧 {@code LIMIT} 到 {@code text2sql.guard.max-rows}</li>
 *   <li>按 {@code blocked-tables} / {@code allowed-tables} 校验所有引用的表（含子查询、CTE）</li>
 * </ol>
 */
@Component
public class SqlGuard {

    private static final Pattern INTO_FILE =
            Pattern.compile("(?i)\\binto\\s+(outfile|dumpfile)\\b");
    private static final Pattern LOCKING_CLAUSE =
            Pattern.compile("(?i)\\b(for\\s+(update|share|no\\s+key\\s+update)|lock\\s+in\\s+share\\s+mode)\\b");
    private static final Pattern STRING_LITERAL =
            Pattern.compile("'(?:''|[^'])*'");

    private final Text2SqlProperties properties;

    public SqlGuard(Text2SqlProperties properties) {
        this.properties = properties;
    }

    /** 校验并返回规范化后的 SQL（已强制 LIMIT）。校验失败抛 {@link SqlGuardException}。 */
    public String validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new SqlGuardException("SQL 为空");
        }

        // JSqlParser 4.9 对 INTO OUTFILE / LOCK IN SHARE MODE 等不一定能解析，
        // 先基于去掉字符串字面量后的 SQL 做拦截，保证给出明确的拒绝原因。
        String scrubbed = STRING_LITERAL.matcher(sql).replaceAll("''");
        if (INTO_FILE.matcher(scrubbed).find()) {
            throw new SqlGuardException("禁止使用 SELECT ... INTO OUTFILE / DUMPFILE");
        }
        if (LOCKING_CLAUSE.matcher(scrubbed).find()) {
            throw new SqlGuardException("禁止使用 FOR UPDATE / 共享锁等锁定语句");
        }

        Statements statements = parse(sql);
        if (statements.size() != 1) {
            throw new SqlGuardException("只允许单条 SQL，实际解析到 " + statements.size() + " 条");
        }

        Statement statement = statements.get(0);
        if (!(statement instanceof Select select) || statement instanceof Values) {
            throw new SqlGuardException("只允许 SELECT 查询，禁止 DML / DDL 等写操作");
        }

        validateTables(statement, select);
        enforceLimit(select);
        return select.toString();
    }

    private Statements parse(String sql) {
        try {
            return CCJSqlParserUtil.parseStatements(sql);
        } catch (JSQLParserException e) {
            throw new SqlGuardException("SQL 语法解析失败: " + e.getMessage(), e);
        }
    }

    private void validateTables(Statement statement, Select select) {
        Set<String> referenced = new LinkedHashSet<>();
        for (String table : new TablesNamesFinder().getTables(statement)) {
            String normalized = normalizeTableName(table);
            if (!normalized.isEmpty()) {
                referenced.add(normalized);
            }
        }
        // 去掉 CTE 别名，避免把 WITH 定义的临时名当成物理表
        referenced.removeAll(cteNames(select));

        Set<String> blocked = normalizeAll(properties.guard().blockedTables());
        for (String table : referenced) {
            if (blocked.contains(table)) {
                throw new SqlGuardException("禁止访问敏感表: " + table);
            }
        }

        Set<String> allowed = normalizeAll(properties.guard().allowedTables());
        if (!allowed.isEmpty()) {
            List<String> denied = referenced.stream()
                    .filter(table -> !allowed.contains(table))
                    .toList();
            if (!denied.isEmpty()) {
                throw new SqlGuardException("表不在白名单内: " + String.join(", ", denied));
            }
        }
    }

    private Set<String> cteNames(Select select) {
        if (select.getWithItemsList() == null) {
            return Set.of();
        }
        Set<String> names = new HashSet<>();
        for (WithItem item : select.getWithItemsList()) {
            if (item.getAlias() != null && item.getAlias().getName() != null) {
                names.add(normalizeTableName(item.getAlias().getName()));
            }
        }
        return names;
    }

    private void enforceLimit(Select select) {
        int maxRows = properties.guard().maxRows();
        Limit limit = select.getLimit();
        if (limit == null) {
            select.setLimit(new Limit().withRowCount(new LongValue(maxRows)));
            return;
        }
        Expression rowCount = limit.getRowCount();
        if (rowCount instanceof LongValue longValue) {
            if (longValue.getValue() > maxRows) {
                limit.setRowCount(new LongValue(maxRows));
            }
        } else {
            // LIMIT ALL / 变量 / 表达式：统一收紧为字面量，防止绕过行数保护
            limit.setRowCount(new LongValue(maxRows));
        }
    }

    private Set<String> normalizeAll(List<String> names) {
        return names.stream()
                .map(SqlGuard::normalizeTableName)
                .collect(Collectors.toSet());
    }

    private static String normalizeTableName(String name) {
        if (name == null) {
            return "";
        }
        String normalized = name.trim().replace("`", "").replace("\"", "");
        int dot = normalized.lastIndexOf('.');
        if (dot >= 0) {
            normalized = normalized.substring(dot + 1);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }
}
