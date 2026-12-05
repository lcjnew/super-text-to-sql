package com.example.text2sql.correction;

import com.example.text2sql.config.Text2SqlProperties;
import com.example.text2sql.connector.QueryResult;
import com.example.text2sql.context.PromptContext;
import com.example.text2sql.context.PromptContextBuilder;
import com.example.text2sql.executor.SqlExecutionException;
import com.example.text2sql.executor.SqlExecutor;
import com.example.text2sql.generator.SqlExtractor;
import com.example.text2sql.generator.SqlGenerator;
import com.example.text2sql.guard.SqlGuard;
import com.example.text2sql.guard.SqlGuardException;

import org.springframework.stereotype.Component;

/**
 * 自然语言 → SQL 主链路，含执行反馈自修复。
 *
 * <pre>
 * 构建上下文 → 生成 SQL → Guard 校验 → Executor 执行
 *                                   ↘ 校验/执行失败 → 报错回喂模型重写 → 重新校验/执行（最多 N 轮）
 * </pre>
 *
 * <p>自修复只针对"校验失败"和"执行失败"，不针对模型调用失败（此时没有可修复的 SQL）。</p>
 */
@Component
public class Text2SqlPipeline {

    private final PromptContextBuilder contextBuilder;
    private final SqlGenerator generator;
    private final SqlExtractor extractor;
    private final SqlGuard guard;
    private final SqlExecutor executor;
    private final int maxRepairRounds;

    public Text2SqlPipeline(PromptContextBuilder contextBuilder,
                            SqlGenerator generator,
                            SqlExtractor extractor,
                            SqlGuard guard,
                            SqlExecutor executor,
                            Text2SqlProperties properties) {
        this.contextBuilder = contextBuilder;
        this.generator = generator;
        this.extractor = extractor;
        this.guard = guard;
        this.executor = executor;
        this.maxRepairRounds = properties.correction().maxRounds();
    }

    public PipelineResult ask(String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question 不能为空");
        }

        PromptContext context = contextBuilder.build(question);
        String sql = extractor.extract(generator.generate(context.prompt()));

        int repairs = 0;
        while (true) {
            try {
                String safeSql = guard.validate(sql);
                QueryResult result = executor.execute(safeSql);
                return new PipelineResult(safeSql, result, repairs > 0);
            } catch (SqlGuardException | SqlExecutionException e) {
                if (repairs >= maxRepairRounds) {
                    throw new Text2SqlException(
                            "SQL 校验/执行失败，已重试 " + repairs + " 轮仍失败: " + e.getMessage(), sql);
                }
                repairs++;
                String repairPrompt = contextBuilder.buildRepairPrompt(context, sql, e.getMessage());
                sql = extractor.extract(generator.generate(repairPrompt));
            }
        }
    }
}
