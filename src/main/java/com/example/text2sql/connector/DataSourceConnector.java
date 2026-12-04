package com.example.text2sql.connector;

/**
 * 数据源接入的统一抽象，屏蔽方言差异。
 *
 * <p>首版实现：{@code MySqlConnector}（待实现）。要求使用只读账号连接，连接池独立隔离。</p>
 */
public interface DataSourceConnector {

    /** 当前数据源的 SQL 方言。 */
    Dialect dialect();

    /** 加载库 Schema：表、字段、类型、注释、主外键。 */
    SchemaInfo loadSchema();

    /** 只读执行 SQL，带超时保护。 */
    QueryResult execute(String sql);

    /** 语法预校验（EXPLAIN / dry-run），不真正执行。 */
    void validateSyntax(String sql);
}
