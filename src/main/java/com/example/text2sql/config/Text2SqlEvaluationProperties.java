package com.example.text2sql.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 评测闭环配置。
 *
 * <pre>
 * text2sql:
 *   evaluation:
 *     golden-set-location: classpath:eval/golden-set.yml   # 支持 classpath: / file:
 * </pre>
 */
@ConfigurationProperties(prefix = "text2sql.evaluation")
public record Text2SqlEvaluationProperties(String goldenSetLocation) {

    public static final String DEFAULT_LOCATION = "classpath:eval/golden-set.yml";

    public Text2SqlEvaluationProperties {
        if (goldenSetLocation == null || goldenSetLocation.isBlank()) {
            goldenSetLocation = DEFAULT_LOCATION;
        }
    }
}
