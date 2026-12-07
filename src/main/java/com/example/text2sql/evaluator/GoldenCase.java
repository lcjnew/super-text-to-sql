package com.example.text2sql.evaluator;

import java.util.List;

/**
 * 黄金集中的单条评测用例。
 *
 * @param id                 用例唯一标识
 * @param question           自然语言问题
 * @param goldenSql          人工编写并 review 的基准 SQL
 * @param expectedResultRows 预期行数（仅作数据自检提示，实际以黄金 SQL 执行结果为准）
 * @param tags               能力标签，用于分 tag 统计
 * @param difficulty         难度：easy / medium / hard
 */
public record GoldenCase(String id, String question, String goldenSql,
                         Integer expectedResultRows, List<String> tags, String difficulty) {

    public GoldenCase {
        tags = tags == null ? List.of() : List.copyOf(tags);
    }

    public boolean hasTag(String tag) {
        return tags.contains(tag);
    }
}
