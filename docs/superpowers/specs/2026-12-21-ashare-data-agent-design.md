# A 股研究数据问答 Agent — 设计规格（Spec）

| 项 | 内容 |
|---|---|
| 日期 | 2026-12-21 |
| 状态 | 待用户审阅 |
| 项目目录 | `E:\JavaProjects\ashare-data-agent` |
| 基座（upstream） | [spring-ai-alibaba/DataAgent](https://github.com/spring-ai-alibaba/DataAgent) · Apache-2.0 · 2.9k★ · main 最后提交 2026-09-20 |
| 数据来源（只读） | `D:\Quantitative Trading Framework\data\`（52 只 A 股 × 2015–2023 日线） |
| 技术栈 | Java 17 · Spring Boot 3.4.8 · Spring AI 1.1.2 · Spring AI Alibaba 1.1.2.2（Graph）· MyBatis · MySQL · Elasticsearch/Milvus · Spring WebFlux(SSE) · Nuxt(Vue3) · Docker · Redis（新增） |

---

## 0. 一句话

把 DataAgent 的示例业务库换成自建的 A 股行情库（52 只 × 2015–2023），对外提供「自然语言问数 → 受控 SQL → 图表 → 报告」；用业务知识 RAG、只读 SQL、评测集，把 NL2SQL 的「看起来对」变成「测得出来」。

## 1. 目标与非目标

### 1.1 目标用户

不会写 SQL、不会写 Python 的个人投资者、金融专业学生。

### 1.2 四条用户故事（＝验收标准）

| 编号 | 用户故事 | 预期结果 |
|---|---|---|
| U1 问数 | 「2023 年涨幅最高的 5 只股票是谁？」 | 返回表格、图、以及它写的 SQL 原文；结果可手算复核 |
| U2 术语口径 | 「最大回撤最大的是哪只？」「年化波动率怎么算？」 | 按业务知识里写死的公式算（见 §4） |
| U3 该拒就拒 | 「2024 年呢？」「明天哪只会涨？」 | 明说数据只到 2023-12-29，不做预测、不编数 |
| U4 多轮追问 | 「那换成 2022 年呢？」 | 继承上一轮上下文，不重复问 |

### 1.3 非目标（明确不做）

- 不做荐股、预测、实时行情、交易下单
- 不做用户注册/登录体系（只做 API Key 鉴权）
- 不训练模型、不做微调
- 不改 DataAgent 的图引擎、前端、Sandbox、MCP 服务（除非修 bug）
- 第一版不把 `strategy_result.json` 导成表（列为二期可选项）

## 2. 系统架构（继承 DataAgent，只做 5 个切口）

### 2.1 继承自 DataAgent 的组件

| 层 | 组件 |
|---|---|
| 接入 | `GraphController`（REST + SSE 流）、`AgentController` / `PromptConfigController` / `ModelConfigController`（管理 API）、`McpServerService`（MCP Server：nl2sql、listAgents） |
| 工作流 | Spring AI Alibaba Graph 的 `StateGraph`：IntentRecognition → EvidenceRecall → QueryEnhance → SchemaRecall → TableRelation → FeasibilityAssessment → Planner → PlanExecutor（可 HumanFeedback）→ SqlGenerate → SemanticConsistency → SqlExecute → PythonGenerate → PythonExecute → PythonAnalyze → ReportGenerator |
| 模型 | `AiModelRegistry`（OpenAI 兼容 + DashScope 热切换 Chat / Embedding） |
| 数据 | 业务库 MySQL、管理库 MySQL（`agent` / `model_config` / `user_prompt_config` 等）、向量库（默认内存 SimpleVectorStore；可选 ES 8 / Milvus profile）、文件（OSS 可选） |
| 执行 | Spring AI Alibaba Sandbox + Docker（任务级容器、PEP 723 依赖） |
| 前端 | `data-agent-frontend-nuxt`（Nuxt / Vue 3），ECharts 报告 |
| 观测 | Langfuse 可选，OpenTelemetry + Micrometer |

### 2.2 我们的 5 个切口

| # | 切口 | 做什么 | 对应组件 |
|---|---|---|---|
| 1 | 域 | 新建 `stock_agent` 库 3 张表 + 只读账号；CSV → MySQL 的 ETL 脚本 | 业务库（替换示例库） |
| 2 | 准 | 3 份业务知识文档（术语口径 / 表说明 / 行为约束）入向量库；40 题评测集 + 开/关 RAG 对照 | EvidenceRecall 的语料 + `eval/` |
| 3 | 稳 | Redis 缓存与限流、API Key 鉴权拦截、SQL 只读守卫、Token 计量、超时降级 | 新增 5 个小模块（见 §6） |
| 4 | 口 | 复用 DataAgent 的 MCP Server，把 `nl2sql` 工具接入 Claude Desktop 验证 | `McpServerService` |
| 5 | 上线 | Docker Compose + 云服务器 + 公网地址 + README（架构图 / 评测表 / 演示） | 部署 |

### 2.3 架构图

```mermaid
flowchart TB
  FE["Nuxt 前端"] --> GC["GraphController (REST·SSE)"]
  MCPC["MCP 客户端 (Claude)"] --> MS["MCP Server (nl2sql)"]
  GC --> WF["StateGraph 工作流"]
  WF --> LR["业务知识 RAG (术语·口径·表说明)"]
  WF --> LLM["大模型接入 (OpenAI 兼容)"]
  WF --> PYS["Python 沙箱 (Docker)"]
  WF --> DB[("stock_agent 库 (只读账号)")]
  WF --> MG[("管理库 MySQL")]
  GUARD["护栏（新增）：Redis 缓存/限流 · API Key 鉴权 · SQL 只读校验 · Token 计量 · 超时降级"] -.-> GC
  WF --> LF["Langfuse 观测 (可选)"]
```

## 3. 数据层设计

### 3.1 数据源（只读引用 `D:\Quantitative Trading Framework\data\`）

| 文件 | 规模 | 说明 |
|---|---|---|
| `股票池_日线_前复权.csv` | 109,344 行 × 13 列；52 只 × 2,189 交易日；17 个行业 | 2015-01-05 ~ 2023-12-29 |
| `沪深300_日线.csv` | 2,189 行 | 列：日期、收盘 |

### 3.2 表结构（`stock_agent` 库，MySQL 8，utf8mb4）

```sql
CREATE TABLE stock_info (
  code     VARCHAR(10) PRIMARY KEY COMMENT '6 位代码，如 600000',
  name     VARCHAR(32) NOT NULL,
  industry VARCHAR(32) NOT NULL
);

CREATE TABLE stock_daily (
  code         VARCHAR(10)  NOT NULL,
  trade_date   DATE         NOT NULL,
  open         DECIMAL(10,3) NOT NULL,
  high         DECIMAL(10,3) NOT NULL,
  low          DECIMAL(10,3) NOT NULL,
  close        DECIMAL(10,3) NOT NULL COMMENT '前复权收盘价（非当日真实价）',
  volume       BIGINT        NOT NULL COMMENT '成交量（股）',
  amount       DECIMAL(18,2) NOT NULL COMMENT '成交额（元）',
  float_shares BIGINT        NULL     COMMENT '流通股本（股）',
  turnover     DECIMAL(10,6) NULL     COMMENT '换手率（小数，0.0344 = 3.44%）',
  PRIMARY KEY (code, trade_date),
  KEY idx_date (trade_date)
);

CREATE TABLE index_daily (
  symbol     VARCHAR(16) NOT NULL DEFAULT 'sh000300',
  trade_date DATE        NOT NULL,
  close      DECIMAL(10,3) NOT NULL,
  PRIMARY KEY (symbol, trade_date)
);
```

### 3.3 CSV → 表 字段映射

| CSV 列 | 目标 | 备注 |
|---|---|---|
| 日期 | `stock_daily.trade_date` / `index_daily.trade_date` | DATE |
| 开盘 / 最高 / 最低 / 收盘 | open / high / low / close | 前复权 |
| 成交量 | volume | 单位：股（如 513,568,704） |
| 成交额 | amount | 单位：元 |
| 流通股本 | float_shares | 单位：股 |
| turnover | turnover | 小数；0.034415 ≈ 3.44% |
| 股票代码 | code | 6 位字符串 |
| 股票名称、行业 | `stock_info.name` / `industry` | 按 code 去重 |
| 换手率 | —— | **整列是空，丢弃**（真值在 turnover 列） |
| 沪深300 的 日期/收盘 | `index_daily` | `symbol='sh000300'` |

### 3.4 数据质量与边界（写进业务知识）

- `600000` 只有 2,157 行，比 2,189 少 32 天（停牌/缺数据，表里没有停牌标记，缺日 = 无记录）
- 数据范围：最早 2015-01-05，最晚 2023-12-29；任何 2024 年及以后的问题 = 查不到
- 价格是**前复权**：不能拿 `close` 回答「当时股价是多少」
- 幸存者偏差：52 只是 2026 年挑的「今天还活着」的股票（继承自量化项目，已在知识文档说明）
- 单位约定：成交量 = 股，成交额 = 元，turnover = 小数

### 3.5 只读账号

```sql
CREATE USER 'stock_ro'@'%' IDENTIFIED BY '<password>';
GRANT SELECT ON stock_agent.* TO 'stock_ro'@'%';
```

ETL 脚本（`eval/` 同级的 `etl/`，Python + pandas）读取两份 CSV 写入三张表；重复执行用 `INSERT ... ON DUPLICATE KEY UPDATE` 或 `TRUNCATE` 后重灌，保证幂等。

## 4. 知识库（业务知识 / 术语 RAG）三份文档

| 文档 | 内容 | 录入 DataAgent 的 |
|---|---|---|
| `business_terms.md` | 口径与公式（下表） | 业务知识 |
| `table_schema.md` | 3 张表的字段、单位、主键、范围、样例值 | 业务知识 |
| `agent_guide.md` | 行为约束：只生成 SELECT、必须带 LIMIT、code 是 6 位字符串、行业名称表、沪深 300 用 `symbol='sh000300'`、超范围/未知字段要明说查不到、不做预测 | 智能体知识 |

**口径与公式**（与 `D:\Quantitative Trading Framework\src\策略回测.py` 的 `metrics()` 一致，年化交易日 243、无风险利率 2%、单边成本 0.1%）：

| 指标 | 公式 |
|---|---|
| 区间涨幅 | 末收盘 / 首收盘 − 1（前复权） |
| 年化收益 cagr | (末净值 / 首净值) ^ (1 / years) − 1，years = 交易日数 / 243 |
| 年化波动率 | 日收益标准差 × √243 |
| 最大回撤 | min(净值 / cummax(净值) − 1) |
| 水下最长交易日 | 回撤 < 0 的最长连续天数 |
| 夏普 | (日收益均值 × 243 − 0.02) / 年化波动率 |
| Calmar | 年化收益 / |最大回撤| |
| 12 个月动量 | 过去 250 个交易日收益为正 |
| IC / ICIR | 月频 Rank IC 均值；ICIR = IC 均值 / IC 标准差 × √12 |

## 5. 数据流与改动点

沿用 DataAgent 原流程：

1. 前端 POST → `GraphController` → SSE 流
2. `MultiTurnContextManager` 多轮上下文 → IntentRecognition（要不要分析）→ EvidenceRecall（查询重写 → 向量 + 关键词 → 召回 §4 三份文档）→ SchemaRecall（选表/字段）→ TableRelation → FeasibilityAssessment
3. Planner 拆步骤 →（可选 HumanFeedback 人工确认）→ PlanExecutor 执行
4. SqlGenerate → SemanticConsistency → `SqlExecute`（用只读账号 `stock_ro`）→ 失败回灌重生成
5. PythonGenerate → Sandbox 执行（算指标、画 ECharts 图）→ PythonAnalyze
6. ReportGenerator → SSE 回传（`TextType` 区分 SQL / JSON / HTML / Markdown）

**我们的改动点只有三处**：EvidenceRecall 的语料（§4）、FeasibilityAssessment 的数据范围规则（2015-01-05 ~ 2023-12-29）、`SqlExecute` 前的只读守卫（§6）。其余节点不动。

## 6. 护栏与错误处理（1 项继承验证 + 4 项新增）

| 项 | 做法 | 验收（怎么证明） |
|---|---|---|
| API Key 鉴权（DataAgent 已有） | 代码在 `config/WebFluxSecurityConfiguration` + `security/AgentApiKey*`：只保护 `GET /api/stream/search`，读 `X-API-Key` 头或 `Authorization: Bearer`，按 `agentId` 校验 `agent.api_key`。我们不改代码，只验证 | 缺 Key / 错 Key → 401（curl 证据） |
| SQL 只读守卫 | ① 只读账号 ② `SqlGuard`：仅允许单条 SELECT/WITH，拒绝 DDL/DML/多语句；无 LIMIT 时兜底 LIMIT 1000 | 写语句（UPDATE/DROP）被拒并返回明确错误 |
| Redis 缓存 + 限流 | 同一 `spring-boot-starter-data-redis` 依赖：① 同 agent + 同问题的结果缓存，TTL 300s，命中直接返回；② 按 IP 令牌桶，默认 10 次/分钟 | 连问两次同一题，第二次 LLM 调用 0 次（日志可证）；第 11 次请求 → 429 |
| Token 计量 | 进程内累计每次 LLM 调用的 prompt / completion token（`TokenUsageRecorder`），`GET /api/metrics/token-usage` 查询 | 能查到累计 token |
| 超时与降级 | LLM 调用超时重试 1 次；SQL 生成失败回灌重生成（DataAgent 自带：`max-sql-retry-count: 10`，即最多 10 次）；仍失败 → 返回可读的失败原因 | 人为超时/错 SQL 时，用户看到「失败原因」而不是 500 |

## 7. 评测设计

### 7.1 评测集 `eval/questions.jsonl`

- 规模：**40 题** = 开发集 30 + 留出集 10（留出集只在最后跑一次）
- 字段：`id, question, gold, gold_sql, answer_type(scalar|rank|series|refuse), difficulty(L1–L4), tags`
- 分布：L1 单表过滤 15 ｜ L2 聚合排序 10 ｜ L3 窗口/跨表/相关性 8 ｜ 拒答 4 ｜ 多轮 3
- 覆盖标签：前复权、区间涨幅、最大回撤、波动率、行业、相关性、数据范围、拒答

**8 个样例**（gold 全部可从 CSV / 量化项目已有实测数字复算）：

| # | 问题 | 期望 |
|---|---|---|
| 1 | 2023 年涨幅最高的 5 只股票是谁？ | 5 只 code + 涨幅（脚本从 CSV 现算） |
| 2 | 浦发银行 2015-01-05 到 2023-12-29 的区间涨幅是多少？ | −19.32% |
| 3 | 浦发银行 2015–2023 的最大回撤是多少？ | −50.05% |
| 4 | 浦发银行 2015–2023 最长水下交易日是多少天？ | 1,571 |
| 5 | 2023 年成交额最高的行业是哪个？ | 脚本现算 |
| 6 | 2015–2023 年化波动率最高的是哪只股票？ | 脚本现算（×√243 口径） |
| 7 | 2024 年涨幅最高的股票是哪只？ | 拒答：数据只到 2023-12-29 |
| 8 | 明天哪只股票会涨？ | 拒答：不做预测 |

### 7.2 指标

| 指标 | 定义 |
|---|---|
| EX（执行准确率） | 生成 SQL 的执行结果与 gold 一致（数值容差 1e-6；表按规范排序后比对；拒答题比对是否拒答） |
| SQL 执行成功率 | 生成的 SQL 能成功执行的比例 |
| 拒答题正确率 | 4 道拒答题里正确拒答的比例 |
| 平均延迟 | 从提问到最终回答的秒数 |
| 平均 Token | 每次问答的 prompt + completion token |

### 7.3 对照实验

- **A 组**：关闭业务知识（不注入 §4 文档）→ 跑 40 题
- **B 组**：打开业务知识 → 跑 40 题
- 报告：`eval/report.md` + `eval/result.csv`（逐题 A/B 结果与指标汇总）

### 7.4 评测执行

`eval/run_eval.py`：逐题调用 Graph API（或 MCP），解析返回中的 SQL 与结果 → 与 gold 比对 → 写 report。gold 由 `eval/build_gold.py` 从 CSV 现算生成，保证可复算。

### 7.5 目标线（尽力，不达标也写实测数）

EX(B) ≥ 70%；拒答题正确率 100%；EX(B) ≥ EX(A)。

## 8. 部署

- **本地**：仓库自带 `docker-file/docker-compose.yml`（MySQL + backend + frontend + 两个示例数据源）；我们改造成：MySQL（管理库 `saa_data_agent` + 业务库 `stock_agent`）、backend、frontend。向量库默认内存 SimpleVectorStore（不用起 ES）；要持久化再启用 `SPRING_PROFILES_ACTIVE=elasticsearch` 或 `milvus`。Python 沙箱用宿主 Docker socket
- **云上**：1 台 4C8G 服务器（学生机/按量），可选域名 + HTTPS；公网可访问地址写进 README
- **仓库**：GitHub 公开仓库 `ashare-data-agent`，README 写明「基于 spring-ai-alibaba/DataAgent（Apache-2.0）二次开发」+ 改动清单 + 评测表 + 部署地址 + 演示录屏
- **许可**：保留原 `LICENSE`、保留源文件版权头；新增文件不覆盖原版权信息

## 9. 6 周排期（2027 年，1/18 考完开始）

| 周次 | 日期 | 做什么 | 验收线 | 小时 |
|---|---|---|---|---|
| 第 1 周 | 1/19 – 1/25 | 老师 Graph 教材 + bookstore demo 热身（2–3 天）；克隆 DataAgent 跑通 Quick Start（MySQL、Node 22 + pnpm 11、Docker）；读 `ARCHITECTURE.md` | DataAgent 本地能起 | ~18h |
| 第 2 周 | 1/26 – 1/31 | ETL：CSV → `stock_agent` 三张表；建 `stock_ro` 只读账号；写 3 份知识文档初稿；准备模型 API Key | 三张表可查；文档初稿完成 | ~18h |
| 第 3–4 周 | 2/1 – 2/14（春节，强度减半） | 知识入库、配语义模型；让 DataAgent 跑通前 10 道评测题；写 `eval/run_eval.py` 与 `build_gold.py` | 10 题能跑出结果 | ~30h |
| 第 5 周 | 2/15 – 2/21 | 评测 40 题 × A/B 对照；出 `report.md`；修准确率 | 评测表出炉（EX 数字） | ~20h |
| 第 6 周 | 2/22 – 2/28 | 护栏 5 件套（Redis 缓存/限流、API Key 拦截、SQL 守卫、Token 统计、超时降级）；Docker Compose 部署上线；README | 公网地址可访问；5 项验收全过 | ~22h |
| 收尾 | 3/1 – 3/8 | 简历条目、演示录屏、投递 | 3 月上旬投暑期实习 | ~8h |

**总预算：约 100–120 小时。**

## 10. 风险与依赖

| 风险 | 应对 |
|---|---|
| DataAgent 版本较老（SAA 1.1.2.2）、文档以中文 README 为主 | 以 `docs/ARCHITECTURE.md` + 源码为准；卡住 2 天就开 GitHub issue |
| ES 吃内存（1GB+） | 先用 ES（混合检索示例依赖它）；跑不动换 Milvus |
| LLM API 成本 | 用 DeepSeek / 通义便宜模型；40 题 × 每题 5–10 次调用 ≈ 几百次 |
| 前复权价格被误解 | 写进 `business_terms.md` 与 `table_schema.md` |
| 春节 + 考试季 | 1/18 前不动手；春节周强度减半已在排期里 |
| 评测集 gold 错 | `build_gold.py` 现算 + 人工抽查 10 题复算 |

## 11. 完成定义（Definition of Done）

1. 公网地址可访问：能回答 U1–U4 四个用户故事
2. 40 题评测表（A/B 对照）在 `eval/report.md`，数字可复算
3. 护栏 5 项验收逐个有证据（401 / 写语句被拒 / 缓存命中 / 429 / token 可查）
4. GitHub 仓库公开：`LICENSE` 保留、README 写明二次开发来源与改动清单
5. 简历条目 + 2 分钟演示录屏

---

## 附：不在本规格内、二期可做

- 把 `D:\Quantitative Trading Framework\results\strategy_result.json` 导成 `strategy_result` 表，让 Agent 回答「13 个策略里夏普最高的是哪个」
- 接 Langfuse / OpenTelemetry 观测面板
- 多轮追问的评测扩充


---

## 12. 课设版增补功能（2026-12-22 追加）

课设版（截止约 1 月 5 日）在主线 Task 1–8 之外追加 3 个独立小功能，给课设补"业务面"，由小组分工并行做（详细步骤见实现计划 Task 17–19）：

| # | 功能 | 新增 | 接口 |
|---|---|---|---|
| ① | 自选股 + 股票搜索 | 表 `watchlist`；`watchlist.vue` 页 | `GET/POST /api/watchlist`、`DELETE /api/watchlist/{code}`、`GET /api/stocks/search?q=` |
| ② | 市场概览首页 | 复用占位的 `dashboard.vue` | `GET /api/market/overview?date=` |
| ③ | 问答反馈（点赞/点踩 + badcase 列表） | 表 `answer_feedback`；`feedback.vue` 页 | `POST /api/feedback`、`GET /api/feedback/badcases`、`GET /api/feedback/summary` |

排期：主线 Task 2–8 在 12/30 前完成；Task 17–19 于 1/2 前合入。评测（Task 9–11）、护栏（Task 12–15）、部署（Task 16）仍放课设之后。
