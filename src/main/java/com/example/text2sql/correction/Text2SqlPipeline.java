package com.example.text2sql.correction;

import java.util.ArrayList;
import java.util.List;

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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger log = LoggerFactory.getLogger(Text2SqlPipeline.class);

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
        long start = System.currentTimeMillis();

        PromptContext context = contextBuilder.build(question);
        String sql = extractor.extract(generator.generate(context.prompt()));
        String initialSql = sql;
        List<PipelineAttempt> attempts = new ArrayList<>();

        int round = 0;
        while (true) {
            String safeSql;
            try {
                safeSql = guard.validate(sql);
            } catch (SqlGuardException e) {
                attempts.add(new PipelineAttempt(round, sql, false, false, e.getMessage()));
                if (round >= maxRepairRounds) {
                    throw new Text2SqlException(
                            "SQL 校验/执行失败，已重试 " + round + " 轮仍失败: " + e.getMessage(),
                            sql, trace(question, initialSql, attempts, start));
                }
                round = round + 1;
                logRepair(round, e.getMessage(), sql);
                sql = extractor.extract(generator.generate(
                        contextBuilder.buildRepairPrompt(context, sql, e.getMessage())));
                continue;
            }

            try {
                QueryResult result = executor.execute(safeSql);
                attempts.add(new PipelineAttempt(round, safeSql, true, true, null));
                PipelineTrace trace = trace(question, initialSql, attempts, start);
                if (round > 0) {
                    log.info("SQL 经 {} 轮修复后执行成功，耗时 {}ms", round, trace.elapsedMillis());
                }
                return new PipelineResult(safeSql, result, round > 0, trace);
            } catch (SqlExecutionException e) {
                attempts.add(new PipelineAttempt(round, safeSql, true, false, e.getMessage()));
                if (round >= maxRepairRounds) {
                    throw new Text2SqlException(
                            "SQL 校验/执行失败，已重试 " + round + " 轮仍失败: " + e.getMessage(),
                            safeSql, trace(question, initialSql, attempts, start));
                }
                round = round + 1;
                logRepair(round, e.getMessage(), sql);
                sql = extractor.extract(generator.generate(
                        contextBuilder.buildRepairPrompt(context, sql, e.getMessage())));
            }
        }
    }

    private void logRepair(int round, String error, String previousSql) {
        log.info("SQL 第 {} 轮失败，触发自修复：{}；上一次 SQL：{}",
                round, error, abbreviate(previousSql));
    }

    private PipelineTrace trace(String question, String initialSql,
                                List<PipelineAttempt> attempts, long start) {
        return new PipelineTrace(question, initialSql, attempts, System.currentTimeMillis() - start);
    }

    private static String abbreviate(String sql) {
        if (sql == null) {
            return "";
        }
        String oneLine = sql.replaceAll("\\s+", " ").strip();
        return oneLine.length() <= 200 ? oneLine : oneLine.substring(0, 200) + "...";
    }
}
