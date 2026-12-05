package com.example.text2sql.context;

/**
 * 一次问答所需的完整上下文，以及据此渲染出的主 Prompt。
 *
 * @param question 用户原始问题
 * @param dialect  SQL 方言
 * @param schema   渲染后的库结构文本
 * @param glossary 术语表文本
 * @param examples Few-shot 示例文本
 * @param prompt   填入模板后的主 Prompt
 */
public record PromptContext(
        String question,
        String dialect,
        String schema,
        String glossary,
        String examples,
        String prompt) {
}
