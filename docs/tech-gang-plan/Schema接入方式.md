# Schema 接入方式（子文档）

> 主文档：[技术方案.md](技术方案.md) · 对应章节：4.1 Connector / 4.2 Context Builder
> 状态：已实现（`connector/SchemaProvider` 及其实现）

## 1. 问题

组件要生成 SQL，必须先知道"库长什么样"（表、字段、类型、注释、主键）。
不同公司对权限和数据敏感性的要求不同，因此 Schema 来源做成**可插拔的三种方式**，由使用方按自身情况选择。

## 2. 三种接入方式

| 方式 | 实现 | 配置 | 适用场景 |
|---|---|---|---|
| A. 自动抽取（默认） | `JdbcSchemaProvider` | 零配置，只读数据源就绪即生效 | 能直连库的大多数场景 |
| B. DDL 文件 | `FileSchemaProvider` + `DdlParser` | `provider: file` + `location` | 不能直连库（安全审计）、或想裁剪表/追加业务注释 |
| C. 编程式 | 使用方实现 `SchemaProvider` | 注册为 Spring Bean 即可 | 脱敏、合并多数据源等精细控制 |

统一抽象：

```java
public interface SchemaProvider {
    SchemaInfo load();   // 表、字段、类型、注释、主键
}
```

## 3. 配置说明

```yaml
text2sql:
  schema:
    provider: jdbc                                              # jdbc（默认）| file
    location: classpath:eval/sample-db/schema.sql               # provider=file 时生效
```

- `provider: jdbc`（方式 A）：启动后首次调用时从 `information_schema` 抽取，
  包含 `TABLE_COMMENT` / `COLUMN_COMMENT` / 主键（`COLUMN_KEY = 'PRI'`）。
  建议只读账号 + 连接池独立隔离。
- `provider: file`（方式 B）：`location` 支持 `classpath:` 与 `file:` 前缀。
  文件只需包含 `CREATE TABLE` 语句，其余语句（`USE` / `CREATE DATABASE` 等）自动跳过。
- 方式 C：实现 `SchemaProvider` 并注册为 Bean，默认实现通过 `@ConditionalOnMissingBean` 自动让位，
  无需改任何配置。

## 4. 条件装配逻辑

```
使用方注册了 SchemaProvider Bean？
├── 是 → 使用使用方的实现（方式 C，优先级最高）
└── 否 → 按 text2sql.schema.provider 装配
        ├── jdbc（默认）→ JdbcSchemaProvider（方式 A）
        └── file       → FileSchemaProvider（方式 B，必须提供 location）
```

对应代码：`config/Text2SqlSchemaConfiguration`。将来拆分 Starter 时，
该配置类直接迁移为 `AutoConfiguration` 即可。

## 5. 最佳实践

1. **用注释承载业务口径**：方式 B 的 DDL 文件中可以追加业务注释
   （如 `COMMENT 'GMV=已支付不含退款'`），注释会被完整解析进 Prompt 上下文——
   不写代码就能提升准确率，相当于轻量语义层。
2. **缓存**：表结构不常变，`SchemaInfo` 应缓存复用，避免每次生成都全量抽取
   （待实现：定时刷新 / 手动刷新接口）。
3. **敏感表过滤**：`text2sql.guard.blocked-tables` 中的表会在 `PromptContextBuilder`
   渲染 Schema 时剔除（敏感表根本不进 Prompt），同时 `SqlGuard` 在执行前再拦截一次。
4. **大库**：几百张表全量进 Prompt 会超上下文限制，阶段 3 引入 Schema 检索
   （向量 + 表关系图选表），首版限定小库。

## 6. 验证情况

- `DdlParserTest`：用示例库 DDL（`resources/eval/sample-db/schema.sql`）实测，
  表/字段注释、`DECIMAL(12,2)` 类型归一化、主键识别均正确；非 SQL 语句自动跳过。
- `PromptContextBuilderTest`：用内存 `SchemaInfo` 验证 Schema 渲染、术语、Few-shot、
  占位符替换与黑名单过滤。
- `JdbcSchemaProvider`：需要真实 MySQL 才能验证；阶段一云端单测使用内存 Schema，
  未连接真实库。按 README 配好只读库后可手工验证。
