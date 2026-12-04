package com.example.text2sql.config;

import com.example.text2sql.connector.DdlParser;
import com.example.text2sql.connector.FileSchemaProvider;
import com.example.text2sql.connector.JdbcSchemaProvider;
import com.example.text2sql.connector.SchemaProvider;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Schema 来源的条件装配：
 *
 * <ul>
 *   <li>使用方注册了任意 {@link SchemaProvider} Bean（方式 C）→ 默认实现全部让位</li>
 *   <li>否则按 {@code text2sql.schema.provider} 装配：jdbc（默认，方式 A）或 file（方式 B）</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(Text2SqlSchemaProperties.class)
public class Text2SqlSchemaConfiguration {

    @Bean
    @ConditionalOnMissingBean(SchemaProvider.class)
    @ConditionalOnProperty(name = "text2sql.schema.provider", havingValue = "jdbc", matchIfMissing = true)
    JdbcSchemaProvider jdbcSchemaProvider(JdbcTemplate jdbcTemplate) {
        return new JdbcSchemaProvider(jdbcTemplate);
    }

    @Bean
    @ConditionalOnMissingBean(SchemaProvider.class)
    @ConditionalOnProperty(name = "text2sql.schema.provider", havingValue = "file")
    FileSchemaProvider fileSchemaProvider(Text2SqlSchemaProperties properties) {
        if (properties.location() == null || properties.location().isBlank()) {
            throw new IllegalStateException(
                    "text2sql.schema.provider=file 时必须配置 text2sql.schema.location");
        }
        return new FileSchemaProvider(new DefaultResourceLoader(), ddlParser(), properties.location());
    }

    @Bean
    @ConditionalOnMissingBean
    DdlParser ddlParser() {
        return new DdlParser();
    }
}
