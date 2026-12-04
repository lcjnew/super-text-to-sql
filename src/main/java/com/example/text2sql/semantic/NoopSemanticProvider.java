package com.example.text2sql.semantic;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * 默认空实现：不提供任何业务语义，保证框架开箱即用。
 * 使用者可实现 {@link SemanticProvider} 并声明为 {@code @Primary} 来注入自己的语义层。
 */
@Component
public class NoopSemanticProvider implements SemanticProvider {

    @Override
    public Optional<String> fieldMeaning(String table, String column) {
        return Optional.empty();
    }

    @Override
    public Optional<String> metricDefinition(String metricName) {
        return Optional.empty();
    }

    @Override
    public List<Example> fewShotExamples(String question, int topK) {
        return List.of();
    }
}
