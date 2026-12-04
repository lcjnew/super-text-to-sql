/**
 * SQL 生成：基于 Spring AI ChatModel，把上下文 + 问题交给 LLM 产出 SQL。
 * <p>Prompt 模板见 resources/prompts/，输出解析：剥离 markdown 代码块、校验单条 SELECT。</p>
 */
package com.example.text2sql.generator;
