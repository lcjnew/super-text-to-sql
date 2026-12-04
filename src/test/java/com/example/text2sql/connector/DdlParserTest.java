package com.example.text2sql.connector;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class DdlParserTest {

    private final DdlParser parser = new DdlParser();

    @Test
    void shouldParseSampleDbDdl() throws IOException {
        String ddl;
        try (InputStream in = getClass().getResourceAsStream("/eval/sample-db/schema.sql")) {
            assertThat(in).as("示例库 DDL 应存在于 classpath").isNotNull();
            ddl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }

        SchemaInfo schema = parser.parse(ddl);

        // CREATE DATABASE / USE 语句被跳过，只保留 2 张表
        assertThat(schema.tables()).hasSize(2);

        SchemaInfo.TableInfo anchor = schema.tables().get(0);
        assertThat(anchor.name()).isEqualTo("anchor");
        assertThat(anchor.comment()).isEqualTo("主播表");
        assertThat(anchor.columns()).extracting(SchemaInfo.Column::name)
                .containsExactly("id", "nickname", "signed_date");

        SchemaInfo.Column id = anchor.columns().get(0);
        assertThat(id.type()).isEqualTo("BIGINT");
        assertThat(id.comment()).isEqualTo("主播ID");
        assertThat(id.primaryKey()).isTrue();

        SchemaInfo.TableInfo sales = schema.tables().get(1);
        assertThat(sales.name()).isEqualTo("live_sales");
        assertThat(sales.comment()).isEqualTo("直播成交流水");

        SchemaInfo.Column gmv = sales.columns().stream()
                .filter(c -> "gmv".equals(c.name()))
                .findFirst().orElseThrow();
        assertThat(gmv.type()).isEqualTo("DECIMAL(12,2)");
        assertThat(gmv.comment()).isEqualTo("成交金额（元）");
        assertThat(gmv.primaryKey()).isFalse();
    }

    @Test
    void shouldSkipUnparsableStatements() {
        SchemaInfo schema = parser.parse("""
                这不是 SQL;
                CREATE TABLE t (id BIGINT PRIMARY KEY COMMENT '主键');
                """);
        assertThat(schema.tables()).hasSize(1);
        assertThat(schema.tables().get(0).columns().get(0).comment()).isEqualTo("主键");
    }
}
