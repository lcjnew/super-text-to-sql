package com.example.text2sql.config;

import com.example.text2sql.generator.SqlGenerator;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 主链路 Bean 装配。
 *
 * <p>除 {@link SqlGenerator} 外，其余组件（context / guard / executor / correction / api）
 * 均通过 {@code @Component} + 构造器注入装配。{@link SqlGenerator} 需要以
 * {@link ChatClient.Builder} 为输入，因此在配置类中显式声明。</p>
 */
@Configuration
@EnableConfigurationProperties({Text2SqlProperties.class, Text2SqlEvaluationProperties.class})
public class Text2SqlConfiguration {

    @Bean
    SqlGenerator sqlGenerator(ChatClient.Builder chatClientBuilder) {
        return new SqlGenerator(chatClientBuilder.build());
    }
}
