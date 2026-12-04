package com.example.text2sql.connector;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

/**
 * 方式 B：从 DDL 文件加载 Schema（无法直连库、或想人工裁剪/增强注释时使用）。
 *
 * <p>通过 {@code text2sql.schema.location} 指定文件位置，支持 {@code classpath:} 与
 * {@code file:} 前缀。文件中只需包含 CREATE TABLE 语句，注释（COMMENT）会作为
 * 重要的 Prompt 上下文被保留，使用方可在 DDL 里追加业务口径注释来提升准确率。</p>
 */
public class FileSchemaProvider implements SchemaProvider {

    private final ResourceLoader resourceLoader;
    private final DdlParser ddlParser;
    private final String location;

    public FileSchemaProvider(ResourceLoader resourceLoader, DdlParser ddlParser, String location) {
        this.resourceLoader = resourceLoader;
        this.ddlParser = ddlParser;
        this.location = location;
    }

    @Override
    public SchemaInfo load() {
        Resource resource = resourceLoader.getResource(location);
        if (!resource.exists()) {
            throw new IllegalStateException("DDL 文件不存在: " + location);
        }
        try {
            String ddl = resource.getContentAsString(StandardCharsets.UTF_8);
            return ddlParser.parse(ddl);
        } catch (IOException e) {
            throw new IllegalStateException("读取 DDL 文件失败: " + location, e);
        }
    }
}
