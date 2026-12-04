package com.example.text2sql.connector;

/**
 * Schema 来源的统一抽象：告诉框架"这个库长什么样"。
 *
 * <p>三种接入方式（按灵活性递增）：</p>
 * <ul>
 *   <li>方式 A（默认）：{@link JdbcSchemaProvider} —— 配好只读数据源后自动从
 *       information_schema 抽取表、字段、注释、主键，使用者零配置</li>
 *   <li>方式 B：{@link FileSchemaProvider} —— 不能直连库时，提供 DDL 文件
 *       （{@code text2sql.schema.location}），框架解析后使用</li>
 *   <li>方式 C：使用者直接实现本接口并注册为 Spring Bean（自动覆盖默认实现），
 *       适合脱敏、裁剪表、合并多数据源等精细控制</li>
 * </ul>
 */
public interface SchemaProvider {

    /** 加载数据库 Schema：表、字段、类型、注释、主键。 */
    SchemaInfo load();
}
