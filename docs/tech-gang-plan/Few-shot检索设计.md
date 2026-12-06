# Few-shot 检索设计（阶段三草案）

> 主文档：[技术方案.md](技术方案.md)｜阶段一实现：[阶段一-最小链路.md](阶段一-最小链路.md)
> 状态：**仅设计，未实现**。阶段一保持 `NoopSemanticProvider` 空实现不变，本文供阶段三“提准”落地时参考。

## 1. 背景与问题

阶段一通过 `SemanticProvider#fewShotExamples(question, topK)` 暴露 Few-shot 扩展点：

```java
public interface SemanticProvider {
    Optional<String> fieldMeaning(String table, String column);
    Optional<String> metricDefinition(String metricName);
    List<Example> fewShotExamples(String question, int topK);
}
```

实际接入时会出现两个结构性问题：

1. **业务维度被绑到了代码维度。** 默认实现是 `@Component`，业务实现需加 `@Primary` 才能注入，意味着一个进程只能有一个“主实现”。当存在订单、用户、商品、会员等多个业务时，要么把全部语义塞进一个类，要么无法同时生效。
2. **问题不带业务标签。** 用户提问不会声明“这是订单业务”，因此无法按业务选择实现。按业务做 Bean 路由的前提不成立。

结论：**业务不应按 Bean 切分，而应作为数据维度；检索能力应统一，业务内容可分布维护。**

## 2. 设计目标与非目标

| 目标 | 说明 |
|---|---|
| 业务与代码解耦 | 业务团队只维护示例数据，不实现检索逻辑 |
| 多业务共存 | 订单/用户/商品/会员示例可独立维护、独立发布 |
| 相关性统一 | 归一化、召回、打分、截断只有一套规范 |
| 可渐进落地 | 先静态池 + 关键词/表名打分，再按收益引入向量检索 |

非目标：

- 不在阶段一改动主链路行为与接口签名。
- 不追求“一个通用模型直接理解所有业务”，相关性仍靠数据质量。
- 不引入按业务分类器的强路由（分错即全错）。

## 3. 架构：数据源与检索器分层

```
ExampleSource（N 个，按业务/仓库分布）
        │  只提供数据：question + sql + domain + tables + tags
        ▼
FewShotRetriever（1 个，统一规范）
        │  归一化 → 多路召回 → 元数据加权 → 重排 → 去重 → token 预算截断
        ▼
topK 示例 → Prompt {examples}
```

- `ExampleSource`：多实现，各自贡献数据；不参与打分，避免各业务逻辑不一致。
- `FewShotRetriever`：单实现，集中定义相关性规范；输入包含问题与当前可见 Schema。
- `SemanticProvider`：保留为兼容门面，内部委托给 `FewShotRetriever`，避免破坏阶段一调用方。

## 4. 数据契约

现有 `Example` 只有 `question` / `sql`，无法支撑分业务与混合检索，建议扩展为：

```java
record Example(
        String id,
        String question,
        String sql,
        String domain,              // order / user / product / member ...
        Set<String> tables,         // SQL 引用的表，用于与可见 Schema 求交
        Set<String> tags,           // aggregation / time_filter / join ...
        String dialect,             // mysql
        String schemaVersion        // 用于发现示例过期
) {}
```

检索入参从 `(question, topK)` 扩展为请求对象，补充 Schema 与预算信息：

```java
record RetrievalRequest(
        String question,
        List<String> visibleTables, // 当前 Schema 过滤后的表
        String dialect,
        int topK,
        int tokenBudget             // 按字符/Token 截断，避免长 SQL 挤占上下文
) {}
```

## 5. 检索流程

1. **归一化**：去标点、统一同义词与相对时间表达（上个月 / 上月 / 近 30 天）。
2. **多路召回**：关键词或 BM25、向量相似度分别取候选集。
3. **元数据加权**：示例 `tables` 与 `visibleTables` 重合度高者加分；`domain` 只作加权项，不作硬过滤（问题不带业务标签）。
4. **重排**：综合文本相似度、表重合度、指标/标签匹配。
5. **去重与截断**：按 `id` 去重，按 `tokenBudget` 截断到 `topK`。

不建议只依赖向量：指标名、时间表达、过滤条件（已支付/不含退款）恰是业务语义最重的部分，纯 embedding 容易失手。表名重合是不需要业务分类器就能拿到的高置信信号。

## 6. 多业务组织形态

| 形态 | 适用 | 做法 |
|---|---|---|
| A. 单一示例池 | 业务规模中等，示例数百条 | 所有示例带 `domain` 标签订阅在同一索引中，由 `FewShotRetriever` 统一检索 |
| B. 复合数据源 | 多团队/多仓库，各自发布 | 每个业务模块提供一个 `ExampleSource` Bean，检索器注入 `List<ExampleSource>` 合并候选后统一重排 |

两种形态都不改变“检索器唯一”的前提；区别只在数据如何汇聚。

## 7. 实施顺序（阶段三）

1. 扩展 `Example` 与检索入参，保留旧方法默认适配。
2. 引入 `ExampleSource` 与 `FewShotRetriever`，先实现“静态池 + 关键词 + 表名重合”版本。
3. 用阶段二的黄金集做对照实验，确认 Few-shot 是否带来 execution accuracy 提升。
4. 有正收益再引入向量召回；否则保持轻量实现。
5. 视业务分布决定是否接入复合 `ExampleSource`。

## 8. 风险与约束

| 风险 | 说明 | 应对 |
|---|---|---|
| 示例池与评测集泄漏 | 黄金集既当 Few-shot 又当评测集，指标虚高 | 从黄金集切训练子集，保留 held-out 评测集 |
| 示例过期 | 表/字段变更后模型照抄错误 SQL | 记录 `schemaVersion`，加载时用 `SqlGuard` 与实际 Schema 校验 |
| 敏感数据 | 示例 SQL 含真实值 | 示例只用结构与通用条件，避免真实业务值 |
| 上下文膨胀 | 示例 SQL 过长挤占 Schema | 按 `tokenBudget` 截断，而非固定条数 |
| 方言不一致 | 多方言后示例可能混用 | `dialect` 参与过滤或强加权 |

## 9. 与现有代码的映射

| 位置 | 现状 | 阶段三改动 |
|---|---|---|
| `semantic/Example` | 仅 `question` / `sql` | 增加元数据字段 |
| `semantic/SemanticProvider` | 单一接口，默认空实现，需 `@Primary` | 保留门面，新增 `ExampleSource` / `FewShotRetriever` |
| `context/PromptContextBuilder#renderExamples` | 只透传 `question` 与 `topK`，不做检索 | 改为构造 `RetrievalRequest` 并调用检索器 |
| `context/PromptContextBuilder#buildRepairPrompt` | 复用首次渲染的示例，不重新检索 | 维持复用，避免修复轮次重复检索 |
| `semantic/metricDefinition` | 已声明但主线未使用 | 阶段三决定接入术语/指标渲染或移除 |

## 10. 待决问题

- 示例是否随业务模块以 jar 形式发布，还是统一托管在配置仓库。
- 向量检索使用本地 embedding 模型还是外部服务，需评估依赖与密钥管理。
- 检索失败或示例为空时，是否需要降级到纯 Schema Prompt 并记录指标。
