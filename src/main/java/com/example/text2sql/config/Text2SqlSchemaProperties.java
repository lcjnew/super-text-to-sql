package com.example.text2sql.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Schema 来源配置。
 *
 * <pre>
 * text2sql:
 *   schema:
 *     provider: jdbc    # jdbc（默认，自动抽取）| file（DDL 文件）；注册自定义 SchemaProvider Bean 可整体覆盖
 *     location: classpath:eval/sample-db/schema.sql   # provider=file 时生效
 * </pre>
 */
@ConfigurationProperties(prefix = "text2sql.schema")
public record Text2SqlSchemaProperties(Provider provider, String location) {

    public enum Provider {
        /** 方式 A：只读数据源 + information_schema 自动抽取。 */
        JDBC,
        /** 方式 B：解析使用方提供的 DDL 文件。 */
        FILE
    }

    public Text2SqlSchemaProperties {
        if (provider == null) {
            provider = Provider.JDBC;
        }
    }
}
