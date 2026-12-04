package com.example.text2sql.connector;

import java.util.List;

/**
 * 数据库 Schema 的统一抽象：表、字段、类型、注释、主键。
 *
 * @param tables 全部表元信息
 */
public record SchemaInfo(List<TableInfo> tables) {

    /**
     * 单表元信息。
     *
     * @param name    表名
     * @param comment 表注释
     * @param columns 字段列表
     */
    public record TableInfo(String name, String comment, List<Column> columns) {
    }

    /**
     * 单字段元信息。
     *
     * @param name       字段名
     * @param type       字段类型
     * @param comment    字段注释
     * @param primaryKey 是否主键
     */
    public record Column(String name, String type, String comment, boolean primaryKey) {
    }
}
