package com.example.text2sql.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 业务配置：安全校验、自修复、上下文构建。
 *
 * <pre>
 * text2sql:
 *   guard:
 *     max-rows: 1000
 *     query-timeout-seconds: 10
 *     blocked-tables: []
 *     allowed-tables: []      # 非空时仅允许访问这些表
 *   correction:
 *     max-rounds: 2
 *   context:
 *     few-shot-top-k: 3
 *     glossary:
 *       GMV: 已支付订单金额之和（不含退款）
 * </pre>
 */
@ConfigurationProperties(prefix = "text2sql")
public record Text2SqlProperties(Guard guard, Correction correction, Context context) {

    public Text2SqlProperties {
        if (guard == null) {
            guard = new Guard(1000, 10, List.of(), List.of());
        }
        if (correction == null) {
            correction = new Correction(2);
        }
        if (context == null) {
            context = new Context(3, Map.of());
        }
    }

    /** 安全校验与执行保护。 */
    public record Guard(int maxRows, int queryTimeoutSeconds,
                        List<String> blockedTables, List<String> allowedTables) {

        public Guard {
            if (maxRows <= 0) {
                maxRows = 1000;
            }
            if (queryTimeoutSeconds <= 0) {
                queryTimeoutSeconds = 10;
            }
            blockedTables = blockedTables == null ? List.of() : List.copyOf(blockedTables);
            allowedTables = allowedTables == null ? List.of() : List.copyOf(allowedTables);
        }
    }

    /** 自修复轮数。 */
    public record Correction(int maxRounds) {

        public Correction {
            if (maxRounds < 0) {
                maxRounds = 0;
            }
        }
    }

    /** Prompt 上下文构建。 */
    public record Context(int fewShotTopK, Map<String, String> glossary) {

        public Context {
            if (fewShotTopK < 0) {
                fewShotTopK = 0;
            }
            glossary = glossary == null ? Map.of() : Map.copyOf(glossary);
        }
    }
}
