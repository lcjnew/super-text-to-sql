# super-text-to-sql

把自然语言问题翻译成可执行 SQL，并**自带评测闭环**，能量化每次优化的效果。

- **生态差异化**：Java / Spring AI 生态的 Text-to-SQL 工具（主流开源同类几乎全是 Python）
- **评测闭环**：黄金集 + execution accuracy + 回归报告，改 Prompt / 换模型有没有变好，跑一遍就知道
- **安全执行**：只读账号、SQL 白名单、禁 DML/DDL、强制 LIMIT、超时保护

技术方案见 [docs/tech-gang-plan/技术方案.md](docs/tech-gang-plan/技术方案.md)，**项目进度与代码地图见 [docs/项目进度.md](docs/项目进度.md)**（接手先读这一份）。

## 架构

```
自然语言问题
   → Context Builder（Schema / 业务词典 / Few-shot）
   → SQL Generator（Spring AI ChatModel，模型可插拔）
   → SQL Guard（只读 / 白名单 / 禁 DML·DDL / 强制 LIMIT）
   → Executor（失败则 Self-Correction：报错回喂 → 重写 → 再执行，最多 N 轮）
   → 结果表 + 生成的 SQL

旁路：Evaluator（黄金集 → execution accuracy → 回归报告）
```

## 快速开始

环境要求：JDK 17+、Maven 3.6+、MySQL 8（仅真正执行 SQL 时需要）。

```bash
# 1. 配置模型与数据库（均可通过环境变量覆盖，见 application.yml）
export OPENAI_BASE_URL=https://api.openai.com   # 或任意 OpenAI 兼容端点（DashScope / Ollama 等）
export OPENAI_API_KEY=sk-xxx
export OPENAI_MODEL=gpt-4o-mini
export TEXT2SQL_DB_URL=jdbc:mysql://localhost:3306/text2sql
export TEXT2SQL_DB_USER=text2sql_ro
export TEXT2SQL_DB_PASSWORD=xxx

# 2. 启动
mvn spring-boot:run

# 3. 验证
curl http://localhost:8080/api/ping

# 4. 浏览器打开 http://localhost:8080 （输入自然语言，查看 SQL 与结果表）

# 或直接调接口
curl -X POST http://localhost:8080/api/ask \
  -H 'Content-Type: application/json' \
  -d '{"question":"上个月 GMV 最高的 10 个主播是谁？"}'

# 5. 跑单元测试（不需要真实模型与数据库）
mvn test
```

## 项目结构

```
src/main/java/com/example/text2sql/
├── connector/    # 数据源接入（DataSourceConnector / SchemaProvider 接口，首版 MySQL 实现）
├── context/      # Context Builder（schema / 语义层 / few-shot）
├── generator/    # SQL 生成（Spring AI）
├── guard/        # SQL 安全校验（JSqlParser）
├── executor/     # 执行
├── correction/   # 主链路编排 + 执行反馈自修复
├── evaluator/    # 评测（runner / 指标 / 报告，阶段二）
├── semantic/     # 语义层接口与默认空实现
├── config/       # 条件装配（Schema 来源、业务配置）
└── api/          # REST 入口（POST /api/ask）
src/main/resources/
├── application.yml
├── prompts/      # Prompt 模板（生成 / 修复）
├── static/       # 极简演示页
└── eval/         # 黄金集 + 示例库 DDL
```

## Schema 接入方式

框架需要知道"库长什么样"才能生成 SQL，支持三种方式（`text2sql.schema.*`）：

| 方式 | 配置 | 适用场景 |
|---|---|---|
| A. 自动抽取（默认） | `provider: jdbc`，配好只读数据源即可 | 能直连库的大多数场景，零配置 |
| B. DDL 文件 | `provider: file` + `location: classpath:schema.sql` | 不能直连库（安全审计）、或想裁剪表 / 追加业务注释 |
| C. 编程式 | 实现并注册 `SchemaProvider` Bean | 脱敏、合并多数据源等精细控制 |

## 里程碑

| 阶段 | 内容 | 状态 |
|---|---|---|
| 0 初始化 | 工程搭建、模型接入、只读库连接 | ✅ 已完成 |
| 1 跑通 | Schema 抽取、生成、校验、执行、自修复、REST API、静态页 | ✅ 已完成 |
| 2 评测闭环 | 黄金集、评测器、回归报告 | ⏳ 未开始 |
| 3 提准 | Schema 检索、few-shot、语义层 | ⏳ 未开始 |
| 4 通用化 | 多方言 Connector、模型可插拔 | ⏳ 未开始 |
| 5 开源生态 | MCP Server、Starter、Web UI | ⏳ 未开始 |

原则：先链路完整 + 可评测，再谈通用。
