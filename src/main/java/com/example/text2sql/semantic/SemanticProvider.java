package com.example.text2sql.semantic;

import java.util.List;
import java.util.Optional;

/**
 * 语义层接口（可插拔）：提供业务术语解释、指标口径与 Few-shot 示例。
 *
 * <p>这是"通用（框架）"与"准确（上下文）"的调和点：
 * 框架不硬编码业务含义，由使用者注入实现来提升准确率。</p>
 */
public interface SemanticProvider {

    /** 字段业务含义，如 live_sales.gmv → "直播成交金额"。 */
    Optional<String> fieldMeaning(String table, String column);

    /** 指标口径定义，如 GMV → "已支付订单金额之和，不含退款"。 */
    Optional<String> metricDefinition(String metricName);

    /** 按问题相关性返回 topK 个 Few-shot 示例。 */
    List<Example> fewShotExamples(String question, int topK);
}
