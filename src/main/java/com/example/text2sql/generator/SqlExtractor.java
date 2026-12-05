package com.example.text2sql.generator;

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.Values;

import org.springframework.stereotype.Component;

/**
 * 从模型输出中提取一条 SELECT。
 *
 * <p>容忍：```sql 围栏、输出前后的解释文字、结尾多余的 markdown/空行。
 * 不接受：多条语句、非 SELECT 语句。提取后返回 JSqlParser 规范化后的 SQL。</p>
 */
@Component
public class SqlExtractor {

    private static final Pattern FENCED_BLOCK =
            Pattern.compile("```(?:[a-zA-Z0-9_+-]+)?\\s*\\R?(.*?)```", Pattern.DOTALL);
    private static final Pattern FIRST_SQL_KEYWORD =
            Pattern.compile("(?i)\\b(select|with)\\b");

    private static final int MAX_ABBREVIATION = 160;

    public String extract(String modelOutput) {
        if (modelOutput == null || modelOutput.isBlank()) {
            throw new SqlGenerationException("模型输出为空");
        }

        String candidate = fromFirstSqlKeyword(unfence(modelOutput)).strip();
        if (candidate.isEmpty()) {
            throw new SqlGenerationException("模型输出中未找到 SELECT 语句");
        }

        String parsed = tryParse(candidate);
        if (parsed != null) {
            return parsed;
        }

        // 容忍 SQL 后紧跟解释文字：先尝试截到第一个分号
        int semicolon = candidate.indexOf(';');
        if (semicolon > 0) {
            parsed = tryParse(candidate.substring(0, semicolon));
            if (parsed != null) {
                return parsed;
            }
        }

        // 再容忍 SQL 后面多出的整行解释：逐行丢弃尾部内容
        String[] lines = candidate.split("\\R", -1);
        for (int end = lines.length - 1; end > 0; end--) {
            String prefix = String.join("\n", Arrays.copyOfRange(lines, 0, end)).strip();
            if (prefix.isEmpty()) {
                break;
            }
            parsed = tryParse(prefix);
            if (parsed != null) {
                return parsed;
            }
        }

        throw new SqlGenerationException("无法从模型输出中解析出单条 SELECT：" + abbreviate(modelOutput));
    }

    private String unfence(String text) {
        Matcher matcher = FENCED_BLOCK.matcher(text);
        return matcher.find() ? matcher.group(1).strip() : text;
    }

    private String fromFirstSqlKeyword(String text) {
        Matcher matcher = FIRST_SQL_KEYWORD.matcher(text);
        return matcher.find() ? text.substring(matcher.start()) : text;
    }

    /**
     * 尝试解析：成功返回规范化 SQL；语法错误返回 {@code null}（交给调用方继续裁剪）；
     * 语法合法但不是单条 SELECT 则直接抛错。
     */
    private String tryParse(String sql) {
        if (sql == null || sql.isBlank()) {
            return null;
        }
        try {
            Statements statements = CCJSqlParserUtil.parseStatements(sql);
            if (statements.size() != 1) {
                throw new SqlGenerationException(
                        "模型返回了 " + statements.size() + " 条 SQL，期望单条 SELECT");
            }
            Statement statement = statements.get(0);
            if (!(statement instanceof Select) || statement instanceof Values) {
                throw new SqlGenerationException("模型返回的不是 SELECT 查询：" + abbreviate(sql));
            }
            return statement.toString();
        } catch (JSQLParserException e) {
            return null;
        }
    }

    private static String abbreviate(String text) {
        String oneLine = text.replaceAll("\\s+", " ").strip();
        return oneLine.length() <= MAX_ABBREVIATION
                ? oneLine
                : oneLine.substring(0, MAX_ABBREVIATION) + "...";
    }
}
