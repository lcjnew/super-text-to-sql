package com.example.text2sql.semantic;

/**
 * Few-shot 示例：自然语言问题 + 对应的黄金 SQL。
 *
 * @param question 自然语言问题
 * @param sql      对应 SQL
 */
public record Example(String question, String sql) {
}
