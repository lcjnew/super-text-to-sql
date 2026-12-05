package com.example.text2sql.generator;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.NestedExceptionUtils;

/**
 * 调用 Spring AI {@link ChatClient} 生成 SQL 文本。
 *
 * <p>只负责"拿到模型原始输出"，不负责解析；解析交给 {@link SqlExtractor}。
 * 这样模型调用与输出清洗可以分别测试。</p>
 */
public class SqlGenerator {

    private final ChatClient chatClient;

    public SqlGenerator(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    /** 把完整 Prompt 发给模型，返回原始文本。 */
    public String generate(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new SqlGenerationException("Prompt 不能为空");
        }
        try {
            String content = chatClient.prompt()
                    .user(prompt)
                    .call()
                    .content();
            if (content == null || content.isBlank()) {
                throw new SqlGenerationException("模型返回为空");
            }
            return content;
        } catch (SqlGenerationException e) {
            throw e;
        } catch (RuntimeException e) {
            String cause = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            throw new SqlGenerationException("调用模型失败: " + cause, e);
        }
    }
}
