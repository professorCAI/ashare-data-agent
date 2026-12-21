# A 股研究数据问答 Agent 实现计划

**Goal:** 在 DataAgent 上做出「A 股行情自然语言问数」：`stock_agent` 三张表 + 3 份业务知识文档 + 40 题评测（开/关 RAG 对照）+ 4 项新增护栏（SQL 只读守卫、Redis 缓存/限流、Token 计量），并部署上线。

**Architecture:** 把上游 `spring-ai-alibaba/DataAgent` 合并进项目仓库；`etl/` 把 `D:\Quantitative Trading Framework\data\*.csv` 灌成 `stock_agent` 三张表；`knowledge/` 三份文档作为业务知识/智能体知识录入；评测是仓库外的 Python 脚本（调 SSE 接口、解析 SQL 与结果、比对 gold）；护栏放在新包 `com.alibaba.cloud.ai.dataagent.guard`，只挂 `GraphController` 与 `SqlExecuteNode` 两个点。

**Tech Stack:** Java 17 · Spring Boot 3.4.8 · Spring AI 1.1.2 · Spring AI Alibaba 1.1.2.2（Graph）· MyBatis · MySQL 8 · Redis（新增）· Spring WebFlux(SSE) · Nuxt(Vue 3) + Node 22 + pnpm 11 · Python 3.13（pandas / sqlalchemy / pymysql / requests）· Docker

## Global Constraints

- 工作目录 `E:\JavaProjects\ashare-data-agent`；上游 `https://github.com/spring-ai-alibaba/DataAgent`（Apache-2.0）——保留 `LICENSE` 与源文件版权头，新增 Java 文件抄现有文件的 Apache 头
- 版本：JDK 17、MySQL 8、Node 22+、pnpm 11+、Python 3.13
- 数据范围 2015-01-05 ~ 2023-12-29；`stock_agent` 只给 `stock_ro` 只读账号
- 统一口径：年化交易日 243、无风险利率 2%、单边成本 0.1%（与 `策略回测.py` 一致）
- 不改 DataAgent 的图节点（唯一例外：`SqlExecuteNode` 加一行 `SqlGuard`）、不改前端、不改 Sandbox、不改 MCP
- 新增 Java 代码放新包 `com.alibaba.cloud.ai.dataagent.guard`；新增资料放 `etl/`、`knowledge/`、`eval/`、`scripts/`
- 每个任务结束 `git add` + `git commit`（无文件改动的任务不提交）
- **2027-01-18 考试结束前不执行任何任务**（任务 1 也不提前）
- 执行前若见 `E:\JavaProjects\ashare-data-agent\.git\HEAD.lock`，先删除该空文件

---

## File Structure（新建 / 修改）

| 路径 | 动作 | 职责 |
|---|---|---|
| 仓库根（merge upstream） | 修改 | 导入 DataAgent 全量源码（Apache-2.0） |
| `etl/schema.sql` | 新建 | `stock_agent` 三张表 + `stock_ro` 只读账号 |
| `etl/load_stock.py` | 新建 | CSV → MySQL（幂等重灌 + 7 项计数断言） |
| `knowledge/business_terms.md` | 新建 | 口径与公式（年化 243 / RF 2% / 回撤 …） |
| `knowledge/table_schema.md` | 新建 | 三张表字段说明 |
| `knowledge/agent_guide.md` | 新建 | 智能体行为约束 |
| `eval/questions.jsonl` | 新建 | 40 题（30 开发 + 10 留出） |
| `eval/build_gold.py` | 新建 | 生成 `eval/gold.json`（gold_sql 走 MySQL，gold_py 走 pandas） |
| `eval/gold.json` | 生成 | 标准答案 |
| `eval/run_eval.py` | 新建 | 调 SSE 接口、解析 SQL/结果、比对 gold、写 `result_<tag>.csv` |
| `eval/make_report.py` | 新建 | A/B 对照汇总 `eval/report.md` |
| `scripts/smoke_guards.sh` | 新建 | 401 / 429 / 缓存 验收 |
| `.../guard/SqlGuard.java` | 新建 | SQL 只读守卫（单条 SELECT + 兜底 LIMIT 1000） |
| `.../guard/SqlGuardTest.java`（test 目录） | 新建 | 7 条单测 |
| `.../guard/RateLimitWebFilter.java` | 新建 | Redis 固定窗口限流（默认 10 次/分） |
| `.../guard/AnswerCacheService.java` | 新建 | Redis 问答结果缓存（TTL 300s） |
| `.../guard/TokenUsageRecorder.java` | 新建 | Token 用量累计（内存） |
| `.../guard/TokenUsageController.java` | 新建 | `GET /api/metrics/token-usage` |
| `.../workflow/node/SqlExecuteNode.java` | 修改 | 执行前调 `SqlGuard.enforceReadOnly` |
| `.../controller/GraphController.java` | 修改 | 缓存读/写 |
| `.../service/llm/impls/StreamLlmService.java` | 修改 | `doOnNext(recorder::record)` |
| `.../config/DataAgentConfiguration.java` | 修改 | `llmService(..., TokenUsageRecorder)` |
| `data-agent-management/pom.xml` | 修改 | 加 `spring-boot-starter-data-redis` |
| `data-agent-management/src/main/resources/application.yml` | 修改 | redis + guard 配置 |
| `docker-file/docker-compose.ashare.yml` | 新建 | 部署用 compose（mysql + redis + backend + frontend） |
| `README.md` | 修改 | 二次开发说明 + 评测表 + 地址 |

> 下面路径里的 `.../` 一律指 `data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/`，测试目录指 `data-agent-management/src/test/java/com/alibaba/cloud/ai/dataagent/`。

---

## 阶段一 · 第 1 周（1/19–1/25）：把 DataAgent 跑起来（约 18h）

### Task 1: 把 DataAgent 上游代码合并进仓库

**Files:**
- Modify: 仓库根（git 历史 + 工作树）

**Interfaces:**
- Consumes: 现有 git 仓库（`docs/superpowers/specs/2026-12-21-ashare-data-agent-design.md` 已提交）
- Produces: `data-agent-management/`、`data-agent-frontend-nuxt/`、`docker-file/`、`LICENSE` 等上游文件

- [ ] **Step 1: 先删残留锁文件（如果存在）**

```powershell
del E:\JavaProjects\ashare-data-agent\.git\HEAD.lock
```

- [ ] **Step 2: 添加 upstream 并抓取**

```powershell
cd E:\JavaProjects\ashare-data-agent
git remote add upstream https://github.com/spring-ai-alibaba/DataAgent.git
git fetch upstream main --depth=1
```

Expected: `From https://github.com/spring-ai-alibaba/DataAgent ... [new branch] main -> upstream/main`

- [ ] **Step 3: 合并不相关历史**

```powershell
git merge upstream/main --allow-unrelated-histories -m "chore: import DataAgent upstream baseline (Apache-2.0)"
```

Expected: `Merge made by the 'ort' strategy.` 若报 `docs/superpowers/...` 冲突：两边文件不同名不会冲突；若真冲突就 `git add docs` 后 `git commit`。

- [ ] **Step 4: 验证**

```powershell
git log --oneline -3
dir
```

Expected: 目录里有 `data-agent-management`、`data-agent-frontend-nuxt`、`docker-file`、`LICENSE`、`pom.xml`；`git log` 顶部是 merge commit。

- [ ] **Step 5: Commit**（merge 本身即 commit，无需再提交）

---

### Task 2: 起管理库 MySQL + 起后端

**Files:**
- 无代码改动（本地数据库状态）

**Interfaces:**
- Consumes: Task 1 的 `data-agent-management/src/main/resources/sql/{schema.sql,data.sql}`
- Produces: `http://localhost:8065`（后端）、管理库 `saa_data_agent`

- [ ] **Step 1: 起 MySQL 8 容器（本机已有 MySQL 8 可跳过，改手动建库）**

```powershell
docker run -d --name da-mysql -p 3306:3306 -e MYSQL_ROOT_PASSWORD=root -e MYSQL_DATABASE=saa_data_agent mysql:8.0
```

- [ ] **Step 2: 导入管理库表结构与初始数据**

```powershell
cd E:\JavaProjects\ashare-data-agent\data-agent-management\src\main\resources\sql
docker exec -i da-mysql mysql -uroot -proot saa_data_agent < schema.sql
docker exec -i da-mysql mysql -uroot -proot saa_data_agent < data.sql
```

Expected: 无报错（`schema.sql`、`data.sql` 各导入成功；`product_schema.sql`/`product_data.sql` 是示例业务库，不需要导）

- [ ] **Step 3: 起后端（PowerShell 环境变量）**

```powershell
$env:DATA_AGENT_DATASOURCE_URL="jdbc:mysql://127.0.0.1:3306/saa_data_agent?useUnicode=true&characterEncoding=utf-8&allowPublicKeyRetrieval=true&useSSL=false&serverTimezone=Asia/Shanghai"
$env:DATA_AGENT_DATASOURCE_USERNAME="root"
$env:DATA_AGENT_DATASOURCE_PASSWORD="root"
cd E:\JavaProjects\ashare-data-agent
.\mvnw.cmd -pl data-agent-management spring-boot:run
```

Expected: 日志出现 `Started DataAgentApplication in ... seconds`，端口 8065。

- [ ] **Step 4: 验证**

```powershell
curl.exe -s -o NUL -w "%{http_code}\n" http://localhost:8065/v3/api-docs
```

Expected: `200`

- [ ] **Step 5: Commit**（无改动，不提交）

---

### Task 3: 起前端 + 配模型 + 示例冒烟

**Files:**
- 无代码改动（配置落在管理库 `model_config` 表）

**Interfaces:**
- Consumes: Task 2 的后端（8065）
- Produces: `http://localhost:3000`（Nuxt 前端）；一个可用的对话模型 + Embedding 模型；一个冒烟智能体

- [ ] **Step 1: 起前端**

```powershell
cd E:\JavaProjects\ashare-data-agent\data-agent-frontend-nuxt
pnpm install
pnpm dev
```

Expected: 终端出现 `Local: http://localhost:3000`

- [ ] **Step 2: 配模型**（浏览器打开 http://localhost:3000 → 模型配置）

- 新增**对话模型**：OpenAI 兼容（如 DeepSeek：base-url `https://api.deepseek.com`，model `deepseek-chat`，填自己的 API Key）
- 新增**嵌入模型**：如硅基流动 `BAAI/bge-m3`（或通义 `text-embedding-v3`），填 Key
- 点「测试」→ 通过

Expected: 两个模型状态为可用。

- [ ] **Step 3: 冒烟**：创建一个智能体（名称 `冒烟`）→ 数据源先用仓库示例（`product_schema.sql` + `product_data.sql` 导入到 `saa_data_agent` 即可，或跳过数据源）→ 问一句「一共有多少商品？」→ 看时间线是否走完。

Expected: 有回答（不强求正确，证明链路通）。冒烟完可以把示例智能体删掉。

- [ ] **Step 4: Commit**（无改动，不提交）

---

## 阶段二 · 第 2 周（1/26–1/31）：数据层（约 18h）

### Task 4: `etl/schema.sql` — stock_agent 三张表 + 只读账号

**Files:**
- Create: `etl/schema.sql`

**Interfaces:**
- Produces: 库 `stock_agent`；表 `stock_info` / `stock_daily` / `index_daily`；账号 `stock_ro`（密码 `stock_ro_2027`，只 `SELECT`）

- [ ] **Step 1: 写 `etl/schema.sql`**

```sql
-- stock_agent 业务库：三张表 + 只读账号
CREATE DATABASE IF NOT EXISTS stock_agent DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE stock_agent;

CREATE TABLE IF NOT EXISTS stock_info (
  code     VARCHAR(10) PRIMARY KEY COMMENT '6 位代码，如 600000',
  name     VARCHAR(32) NOT NULL COMMENT '股票名称',
  industry VARCHAR(32) NOT NULL COMMENT '行业'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='股票基本信息（52 只）';

CREATE TABLE IF NOT EXISTS stock_daily (
  code         VARCHAR(10)   NOT NULL,
  trade_date   DATE          NOT NULL,
  open         DECIMAL(10,3) NOT NULL,
  high         DECIMAL(10,3) NOT NULL,
  low          DECIMAL(10,3) NOT NULL,
  close        DECIMAL(10,3) NOT NULL COMMENT '前复权收盘价（非当日真实价）',
  volume       BIGINT        NOT NULL COMMENT '成交量（股）',
  amount       DECIMAL(18,2) NOT NULL COMMENT '成交额（元）',
  float_shares BIGINT        NULL     COMMENT '流通股本（股）',
  turnover     DECIMAL(10,6) NULL     COMMENT '换手率（小数，0.0344=3.44%）',
  PRIMARY KEY (code, trade_date),
  KEY idx_trade_date (trade_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='52 只 A 股 2015-01-05~2023-12-29 前复权日线（109,344 行）';

CREATE TABLE IF NOT EXISTS index_daily (
  symbol     VARCHAR(16)   NOT NULL DEFAULT 'sh000300',
  trade_date DATE          NOT NULL,
  close      DECIMAL(10,3) NOT NULL,
  PRIMARY KEY (symbol, trade_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='沪深 300 日线（2,189 行）';

-- 只读账号：DataAgent 执行 SQL 一律用它
CREATE USER IF NOT EXISTS 'stock_ro'@'%' IDENTIFIED BY 'stock_ro_2027';
GRANT SELECT ON stock_agent.* TO 'stock_ro'@'%';
FLUSH PRIVILEGES;
```

- [ ] **Step 2: 执行**

```powershell
docker exec -i da-mysql mysql -uroot -proot < E:\JavaProjects\ashare-data-agent\etl\schema.sql
```

- [ ] **Step 3: 验证**

```powershell
docker exec -i da-mysql mysql -uroot -proot -e "SHOW TABLES FROM stock_agent; SHOW GRANTS FOR 'stock_ro'@'%';"
```

Expected: 3 张表（stock_daily / stock_info / index_daily）；`GRANT SELECT ON \`stock_agent\`.* TO \`stock_ro\`@\`%\``

- [ ] **Step 4: Commit**

```powershell
cd E:\JavaProjects\ashare-data-agent
git add etl/schema.sql
git commit -m "feat(etl): add stock_agent schema with read-only account"
```

---

### Task 5: `etl/load_stock.py` — CSV → MySQL（幂等）

**Files:**
- Create: `etl/load_stock.py`

**Interfaces:**
- Consumes: `D:\Quantitative Trading Framework\data\股票池_日线_前复权.csv`、`沪深300_日线.csv`；Task 4 的表
- Produces: 三张表的数据；退出码 0 表示 7 项计数全对

- [ ] **Step 1: 装依赖**

```powershell
pip install pandas sqlalchemy pymysql
```

- [ ] **Step 2: 写 `etl/load_stock.py`**

```python
# -*- coding: utf-8 -*-
"""把 D:\\Quantitative Trading Framework\\data 的两份 CSV 灌进 stock_agent 三张表（可重复执行）。

用法：
  python etl/load_stock.py ^
    --pool "D:\\Quantitative Trading Framework\\data\\股票池_日线_前复权.csv" ^
    --index "D:\\Quantitative Trading Framework\\data\\沪深300_日线.csv" ^
    --dsn "mysql+pymysql://root:root@127.0.0.1:3306/stock_agent?charset=utf8mb4"
"""
import argparse
import sys

import pandas as pd
from sqlalchemy import create_engine, text

RENAME = {
    "日期": "trade_date", "开盘": "open", "最高": "high", "最低": "low", "收盘": "close",
    "成交量": "volume", "成交额": "amount", "流通股本": "float_shares",
    "turnover": "turnover", "股票代码": "code", "股票名称": "name", "行业": "industry",
}
DAILY_COLS = ["code", "trade_date", "open", "high", "low", "close",
              "volume", "amount", "float_shares", "turnover"]
CHUNK = 5000
EXPECT = {"stock_info": 52, "stock_daily": 109344, "index_daily": 2189,
          "codes": 52, "dates": 2189, "industries": 17, "600000": 2157}


def load_pool(path):
    df = pd.read_csv(path, dtype={"股票代码": str, "股票名称": str, "行业": str})
    df = df.rename(columns=RENAME)
    if "换手率" in df.columns:
        df = df.drop(columns=["换手率"])            # 整列为空，真值在 turnover
    df["code"] = df["code"].str.strip().str.zfill(6)
    df["trade_date"] = pd.to_datetime(df["trade_date"]).dt.date
    info = df[["code", "name", "industry"]].drop_duplicates("code").reset_index(drop=True)
    daily = df[DAILY_COLS].copy()
    return info, daily


def load_index(path):
    d = pd.read_csv(path, dtype={"日期": str}).rename(columns={"日期": "trade_date", "收盘": "close"})
    d["trade_date"] = pd.to_datetime(d["trade_date"]).dt.date
    d["symbol"] = "sh000300"
    return d[["symbol", "trade_date", "close"]]


def ingest(engine, info, daily, index):
    with engine.begin() as conn:
        conn.execute(text("DELETE FROM stock_daily"))
        conn.execute(text("DELETE FROM stock_info"))
        conn.execute(text("DELETE FROM index_daily"))
    info.to_sql("stock_info", engine, if_exists="append", index=False)
    daily.to_sql("stock_daily", engine, if_exists="append", index=False, chunksize=CHUNK, method="multi")
    index.to_sql("index_daily", engine, if_exists="append", index=False)


def check(engine):
    q = {
        "stock_info": "SELECT COUNT(*) FROM stock_info",
        "stock_daily": "SELECT COUNT(*) FROM stock_daily",
        "index_daily": "SELECT COUNT(*) FROM index_daily",
        "codes": "SELECT COUNT(DISTINCT code) FROM stock_daily",
        "dates": "SELECT COUNT(DISTINCT trade_date) FROM stock_daily",
        "industries": "SELECT COUNT(DISTINCT industry) FROM stock_info",
        "600000": "SELECT COUNT(*) FROM stock_daily WHERE code='600000'",
    }
    got = {k: int(pd.read_sql(text(v), engine).iloc[0, 0]) for k, v in q.items()}
    print("counts:", got)
    bad = {k: (got[k], EXPECT[k]) for k in EXPECT if got[k] != EXPECT[k]}
    if bad:
        print("MISMATCH (got, expect):", bad)
        sys.exit(1)
    print("OK: 7/7 一致")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--pool", required=True)
    ap.add_argument("--index", required=True)
    ap.add_argument("--dsn", required=True)
    a = ap.parse_args()
    engine = create_engine(a.dsn)
    info, daily = load_pool(a.pool)
    index = load_index(a.index)
    ingest(engine, info, daily, index)
    check(engine)


if __name__ == "__main__":
    main()
```

- [ ] **Step 3: 跑一次**

```powershell
cd E:\JavaProjects\ashare-data-agent
python etl/load_stock.py --pool "D:\Quantitative Trading Framework\data\股票池_日线_前复权.csv" --index "D:\Quantitative Trading Framework\data\沪深300_日线.csv" --dsn "mysql+pymysql://root:root@127.0.0.1:3306/stock_agent?charset=utf8mb4"
```

Expected: `counts: {'stock_info': 52, 'stock_daily': 109344, 'index_daily': 2189, 'codes': 52, 'dates': 2189, 'industries': 17, '600000': 2157}` 然后 `OK: 7/7 一致`

- [ ] **Step 4: 再跑一次（幂等验证）** —— 同一命令再执行，Expected 同上（行数不翻倍）。

- [ ] **Step 5: Commit**

```powershell
git add etl/load_stock.py
git commit -m "feat(etl): load A-share CSV into stock_agent tables with count assertions"
```

---

### Task 6: DataAgent 里接入数据源 + 只读验证

**Files:**
- 无代码改动（配置落在管理库）

**Interfaces:**
- Consumes: Task 5 的 `stock_agent`；`stock_ro / stock_ro_2027`
- Produces: 一个正式智能体（记下它的 `agentId`，后面评测要用）

- [ ] **Step 1: UI 建智能体**：前端 → 创建智能体 → 名称 `A股研究`（其他默认）→ 进入配置页。记下浏览器地址里的 `agentId`。
- [ ] **Step 2: 配数据源**：数据源配置 → 新增 → MySQL：host `127.0.0.1`、port `3306`、库 `stock_agent`、user `stock_ro`、password `stock_ro_2027` → 测试连接 → 保存 → 勾选 3 张表 → 点「初始化数据源」。
- [ ] **Step 3: 验证只读账号拒绝写**

```powershell
docker exec -i da-mysql mysql -ustock_ro -pstock_ro_2027 stock_agent -e "UPDATE stock_daily SET close=0 WHERE code='600000'"
```

Expected: `ERROR 1142 (42000): UPDATE command denied to user 'stock_ro'@'...' for table 'stock_daily'`

- [ ] **Step 4: 验证表结构已进 DataAgent**（UI 能看到 3 张表与字段；或：对智能体问一句「stock_daily 有多少行」看是否走通）→ Expected: 返回 109344。

- [ ] **Step 5: Commit**（无改动，不提交）

---

## 阶段三 · 第 2–3 周：知识库

### Task 7: 三份知识文档

**Files:**
- Create: `knowledge/business_terms.md`
- Create: `knowledge/table_schema.md`
- Create: `knowledge/agent_guide.md`

**Interfaces:**
- Produces: 三份纯文本，Task 8 原样贴进 DataAgent 的业务知识 / 智能体知识

- [ ] **Step 1: 写 `knowledge/business_terms.md`**

```markdown
# A 股行情问答 · 业务口径与公式

数据范围：2015-01-05 ~ 2023-12-29。共 52 只 A 股、17 个行业、2,189 个交易日。
所有价格均为**前复权**价（不是当日真实成交价）。

## 基本定义
- 日收益率 r_t = close_t / close_{t-1} - 1
- 区间涨幅 = 末收盘价 / 首收盘价 - 1
- 年化交易日：243 天 / 年（本项目统一口径）
- 无风险利率：2% / 年
- 单边交易成本：0.1%

## 风险与收益指标
- 年化收益 cagr = (末净值 / 首净值) ^ (1 / years) - 1，years = 交易日数 / 243
- 年化波动率 = 日收益率标准差 × √243
- 最大回撤 = min(净值 / 净值的历史最高值 - 1)   （≤ 0 的数）
- 水下最长交易日 = 回撤 < 0 的最长连续交易日数
- 夏普 = (日收益率均值 × 243 - 0.02) / 年化波动率
- Calmar = 年化收益 / |最大回撤|

## 因子检验
- 12 个月动量 = 过去 250 个交易日收益
- IC = 月频 Rank IC（因子值与下期收益的秩相关）的均值
- ICIR = IC 均值 / IC 标准差 × √12

## 常见误解
- 前复权价不是当时真实股价，不能回答「当年多少钱一股」
- 「涨幅最高」默认指区间涨幅（首尾收盘价之比），不是单日涨幅
- 成交额单位是元，成交量单位是股，turnover 是小数（0.0344 = 3.44%）
- 600000 只有 2,157 个交易日（缺 32 天，无停牌标记，缺日 = 无记录）
- 52 只股票是 2026 年挑的「今天仍上市」的股票，存在幸存者偏差
```

- [ ] **Step 2: 写 `knowledge/table_schema.md`**

```markdown
# A 股行情库 table_schema

库名 stock_agent（只读账号 stock_ro）。三张表：

## stock_info（52 行）
| 字段 | 类型 | 说明 | 示例 |
|---|---|---|---|
| code | varchar(10) | 6 位股票代码，主键 | 600000 |
| name | varchar(32) | 股票名称 | 浦发银行 |
| industry | varchar(32) | 行业（17 个） | 银行 |

## stock_daily（109,344 行）
| 字段 | 类型 | 说明 | 单位 / 示例 |
|---|---|---|---|
| code | varchar(10) | 股票代码 | 600000 |
| trade_date | date | 交易日 | 2015-01-05 ~ 2023-12-29 |
| open / high / low / close | decimal(10,3) | 前复权开 / 高 / 低 / 收 | 7.23 |
| volume | bigint | 成交量 | 股（513568704） |
| amount | decimal(18,2) | 成交额 | 元 |
| float_shares | bigint | 流通股本 | 股 |
| turnover | decimal(10,6) | 换手率 | 小数，0.034415 = 3.44% |

主键 (code, trade_date)；索引 trade_date。

## index_daily（2,189 行）
| 字段 | 说明 |
|---|---|
| symbol | 固定 'sh000300'（沪深 300） |
| trade_date | 交易日 |
| close | 收盘点位 |

## 覆盖范围与边界
- 52 只股票、17 个行业、2,189 个交易日（2015-01-05 ~ 2023-12-29）
- 600000 只有 2,157 行（缺 32 天）
- 库里没有：市盈率、市净率、市值、财务指标、北交所 / 全 A 股（只有这 52 只）
- 行业清单以 `SELECT DISTINCT industry FROM stock_info` 为准
```

- [ ] **Step 3: 写 `knowledge/agent_guide.md`**

```markdown
# 智能体行为约束（A 股问数）

1. 只能生成只读查询：单条 SELECT（或 WITH ... SELECT）；禁止 INSERT / UPDATE / DELETE / DROP / ALTER / TRUNCATE。
2. 结果超过 1000 行只取前 1000 行（会自动加 LIMIT）。
3. 股票代码用 6 位字符串，如 '600000'；沪深 300 用 symbol='sh000300'。
4. 日期范围 2015-01-05 ~ 2023-12-29。问到 2024 年及以后，或问「明天 / 预测 / 推荐」，直接回答：数据只到 2023-12-29 / 不做预测。
5. 库里没有的字段（市盈率、市净率、市值、财务数据、北交所股票等）要明说「库里没有这个字段 / 数据」。
6. 指标口径按 business_terms.md（年化 243 天、无风险利率 2%、前复权）。
7. 涨幅默认指区间涨幅（首尾收盘价之比），回答时写明口径。
```

- [ ] **Step 4: 验证（关键词齐全）**

```powershell
cd E:\JavaProjects\ashare-data-agent
findstr /C:"243" knowledge\business_terms.md
findstr /C:"sh000300" knowledge\table_schema.md
findstr /C:"2023-12-29" knowledge\agent_guide.md
```

Expected: 三条命令各打印出至少一行（`business_terms` 含「243」、`table_schema` 含「sh000300」、`agent_guide` 含「2023-12-29」）。

- [ ] **Step 5: Commit**

```powershell
git add knowledge
git commit -m "docs(knowledge): add A-share business terms, schema and agent guide"
```

---

### Task 8: 知识入库 + 同步向量库 + 验证召回

**Files:**
- 无代码改动（配置落在管理库 / 向量库）

**Interfaces:**
- Consumes: Task 7 的三份文档；Task 6 的 `A股研究` 智能体
- Produces: 业务知识（可召回）+ 语义模型 + 智能体知识，已「同步到向量库」

- [ ] **Step 1: 语义模型**：在智能体的语义模型管理里，为 3 张表添加字段映射（至少这些行）：
  - `stock_daily.code` → 股票代码；`stock_daily.trade_date` → 交易日；`stock_daily.close` → 前复权收盘价；`stock_daily.volume` → 成交量（股）；`stock_daily.amount` → 成交额（元）；`stock_daily.turnover` → 换手率（小数）
  - `stock_info.name` → 股票名称；`stock_info.industry` → 行业
  - `index_daily.symbol` → 指数代码（sh000300）；`index_daily.close` → 指数收盘点位
- [ ] **Step 2: 业务知识**：新增 3 条，内容分别粘贴 `knowledge/business_terms.md`、`knowledge/table_schema.md` 的正文；打开「召回」开关。
- [ ] **Step 3: 智能体知识**：把 `knowledge/agent_guide.md` 录入为智能体知识。
- [ ] **Step 4: 点「同步到向量库」**，等状态成功。
- [ ] **Step 5: 验证召回**：运行界面问「年化波动率怎么算？」→ Expected: 回答包含「243」（√243 口径）。问「2024 年涨幅最高的股票」→ Expected: 明说数据只到 2023-12-29（拒答）。
- [ ] **Step 6: Commit**（无改动，不提交）

---

## 阶段四 · 第 3–5 周：评测（约 50h）

### Task 9: `eval/questions.jsonl`（40 题）+ `eval/build_gold.py`

**Files:**
- Create: `eval/questions.jsonl`
- Create: `eval/build_gold.py`
- Create: `eval/gold.json`（生成）

**Interfaces:**
- Produces: `gold.json` 形如 `{"q01": {"type":"scalar","rows":[{"close":"7.23"}]}, "q26": {"type":"scalar","value":-19.32}, "q34": {"type":"refuse"}}`

- [ ] **Step 1: 写 `eval/questions.jsonl`（每行一条；30 dev + 10 test；`gold_py` 只能用 `pct_range / max_drawdown / underwater_days / ann_vol` 四个函数）**

```jsonl
{"id":"q01","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"2015 年 1 月 5 日浦发银行（600000）的收盘价是多少？","gold_sql":"SELECT close FROM stock_daily WHERE code='600000' AND trade_date='2015-01-05'"}
{"id":"q02","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","成交量"],"question":"浦发银行 2015-01-05 的成交量是多少股？","gold_sql":"SELECT volume FROM stock_daily WHERE code='600000' AND trade_date='2015-01-05'"}
{"id":"q03","split":"test","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","跨表"],"question":"2015-01-05 当天收盘价最高的股票是哪只（写股票名称）？","gold_sql":"SELECT s.name FROM stock_daily d JOIN stock_info s ON s.code=d.code WHERE d.trade_date='2015-01-05' ORDER BY d.close DESC LIMIT 1"}
{"id":"q04","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","沪深300"],"question":"2023-12-29 沪深 300 的收盘点位是多少？","gold_sql":"SELECT close FROM index_daily WHERE symbol='sh000300' AND trade_date='2023-12-29'"}
{"id":"q05","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","行业"],"question":"股票池里有多少只银行行业的股票？","gold_sql":"SELECT COUNT(*) FROM stock_info WHERE industry='银行'"}
{"id":"q06","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","行业"],"question":"股票池一共覆盖多少个行业？","gold_sql":"SELECT COUNT(DISTINCT industry) FROM stock_info"}
{"id":"q07","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"股票 000002（万科A）属于哪个行业？","gold_sql":"SELECT industry FROM stock_info WHERE code='000002'"}
{"id":"q08","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"2015 年有多少个交易日有行情数据？","gold_sql":"SELECT COUNT(DISTINCT trade_date) FROM stock_daily WHERE YEAR(trade_date)=2015"}
{"id":"q09","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"600000 在 2020 年有多少个交易日有记录？","gold_sql":"SELECT COUNT(*) FROM stock_daily WHERE code='600000' AND YEAR(trade_date)=2020"}
{"id":"q10","split":"test","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"2023 年贵州茅台（600519）的最高价是多少？","gold_sql":"SELECT MAX(high) FROM stock_daily WHERE code='600519' AND YEAR(trade_date)=2023"}
{"id":"q11","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"2015-06-12 成交量最大的股票是哪只（写名称）？","gold_sql":"SELECT s.name FROM stock_daily d JOIN stock_info s ON s.code=d.code WHERE d.trade_date='2015-06-12' ORDER BY d.volume DESC LIMIT 1"}
{"id":"q12","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","换手率"],"question":"贵州茅台 2023-12-29 的换手率是多少（小数）？","gold_sql":"SELECT turnover FROM stock_daily WHERE code='600519' AND trade_date='2023-12-29'"}
{"id":"q13","split":"test","answer_type":"scalar","difficulty":"L1","tags":["单表过滤","沪深300"],"question":"沪深 300 数据里最早的交易日是哪天？","gold_sql":"SELECT MIN(trade_date) FROM index_daily WHERE symbol='sh000300'"}
{"id":"q14","split":"dev","answer_type":"rows","difficulty":"L1","tags":["单表过滤","数据边界"],"question":"哪只股票的日线记录数少于 2,189 条？请给出代码和记录数。","gold_sql":"SELECT code, COUNT(*) AS cnt FROM stock_daily GROUP BY code HAVING COUNT(*) < 2189"}
{"id":"q15","split":"dev","answer_type":"scalar","difficulty":"L1","tags":["单表过滤"],"question":"2023 年最后一个交易日是哪天？","gold_sql":"SELECT MAX(trade_date) FROM stock_daily WHERE YEAR(trade_date)=2023"}
{"id":"q16","split":"dev","answer_type":"rank","difficulty":"L2","tags":["聚合","区间涨幅"],"question":"2023 年涨幅最高的 5 只股票是谁（按 2023 年内首尾收盘价算）？","gold_sql":"WITH r AS (SELECT code, close, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date) rn1, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date DESC) rn2 FROM stock_daily WHERE trade_date BETWEEN '2023-01-01' AND '2023-12-31') SELECT code, ROUND((MAX(CASE WHEN rn2=1 THEN close END)/MAX(CASE WHEN rn1=1 THEN close END)-1)*100,2) AS pct FROM r GROUP BY code ORDER BY pct DESC LIMIT 5"}
{"id":"q17","split":"dev","answer_type":"scalar","difficulty":"L2","tags":["聚合","成交额","行业"],"question":"2023 年成交额最高的行业是哪个？","gold_sql":"SELECT s.industry FROM stock_daily d JOIN stock_info s ON s.code=d.code WHERE YEAR(d.trade_date)=2023 GROUP BY s.industry ORDER BY SUM(d.amount) DESC LIMIT 1"}
{"id":"q18","split":"test","answer_type":"scalar","difficulty":"L2","tags":["窗口","波动率"],"question":"2015–2023 年化波动率最高的是哪只股票（年化按 243 个交易日，写出代码）？","gold_sql":"WITH r AS (SELECT code, close/LAG(close) OVER (PARTITION BY code ORDER BY trade_date)-1 AS ret FROM stock_daily) SELECT code FROM r WHERE ret IS NOT NULL GROUP BY code ORDER BY STDDEV_SAMP(ret) DESC LIMIT 1"}
{"id":"q19","split":"dev","answer_type":"scalar","difficulty":"L2","tags":["窗口","最大回撤"],"question":"2015–2023 年最大回撤最大的是哪只股票（写出代码）？","gold_sql":"WITH d AS (SELECT code, close, MAX(close) OVER (PARTITION BY code ORDER BY trade_date) AS mx FROM stock_daily) SELECT code FROM d GROUP BY code ORDER BY MIN(close/mx-1) ASC LIMIT 1"}
{"id":"q20","split":"dev","answer_type":"rank","difficulty":"L2","tags":["聚合","区间涨幅"],"question":"2023 年跌幅最大的 5 只股票是谁？","gold_sql":"WITH r AS (SELECT code, close, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date) rn1, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date DESC) rn2 FROM stock_daily WHERE trade_date BETWEEN '2023-01-01' AND '2023-12-31') SELECT code, ROUND((MAX(CASE WHEN rn2=1 THEN close END)/MAX(CASE WHEN rn1=1 THEN close END)-1)*100,2) AS pct FROM r GROUP BY code ORDER BY pct ASC LIMIT 5"}
{"id":"q21","split":"test","answer_type":"scalar","difficulty":"L2","tags":["聚合","区间涨幅"],"question":"2015-01-05 到 2023-12-29 总涨幅最高的是哪只股票（写出代码）？","gold_sql":"WITH r AS (SELECT code, close, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date) rn1, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date DESC) rn2 FROM stock_daily) SELECT code FROM r GROUP BY code ORDER BY MAX(CASE WHEN rn2=1 THEN close END)/MAX(CASE WHEN rn1=1 THEN close END) DESC LIMIT 1"}
{"id":"q22","split":"dev","answer_type":"scalar","difficulty":"L2","tags":["聚合","行业"],"question":"股票数量最多的行业是哪个，有多少只？","gold_sql":"SELECT industry, COUNT(*) AS c FROM stock_info GROUP BY industry ORDER BY c DESC, industry ASC LIMIT 1"}
{"id":"q23","split":"dev","answer_type":"scalar","difficulty":"L2","tags":["聚合","换手率"],"question":"2023 年日均换手率（turnover 的日均值）最高的股票是哪只（写出代码）？","gold_sql":"SELECT code FROM stock_daily WHERE YEAR(trade_date)=2023 GROUP BY code ORDER BY AVG(turnover) DESC LIMIT 1"}
{"id":"q24","split":"dev","answer_type":"scalar","difficulty":"L2","tags":["聚合","年化收益"],"question":"2015–2023 年化收益为正的股票有多少只？","gold_sql":"WITH r AS (SELECT code, close, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date) rn1, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date DESC) rn2 FROM stock_daily) SELECT COUNT(*) FROM (SELECT code FROM r GROUP BY code HAVING MAX(CASE WHEN rn2=1 THEN close END) > MAX(CASE WHEN rn1=1 THEN close END)) t"}
{"id":"q25","split":"dev","answer_type":"scalar","difficulty":"L2","tags":["聚合","沪深300"],"question":"2023 年跑赢沪深 300 的股票有多少只？","gold_sql":"WITH p AS (SELECT code, MAX(CASE WHEN rn2=1 THEN close END)/MAX(CASE WHEN rn1=1 THEN close END)-1 AS pct FROM (SELECT code, close, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date) rn1, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date DESC) rn2 FROM stock_daily WHERE trade_date BETWEEN '2023-01-01' AND '2023-12-31') a GROUP BY code), b AS (SELECT MAX(CASE WHEN rn2=1 THEN close END)/MAX(CASE WHEN rn1=1 THEN close END)-1 AS pct FROM (SELECT close, ROW_NUMBER() OVER (ORDER BY trade_date) rn1, ROW_NUMBER() OVER (ORDER BY trade_date DESC) rn2 FROM index_daily WHERE symbol='sh000300' AND trade_date BETWEEN '2023-01-01' AND '2023-12-31') a) SELECT COUNT(*) FROM p WHERE p.pct > (SELECT pct FROM b)"}
{"id":"q26","split":"dev","answer_type":"scalar","difficulty":"L3","tags":["区间涨幅","前复权"],"question":"浦发银行（600000）2015-01-05 到 2023-12-29 的区间涨幅是多少（百分比，保留两位小数）？","gold_py":"pct_range('600000')"}
{"id":"q27","split":"test","answer_type":"scalar","difficulty":"L3","tags":["最大回撤"],"question":"浦发银行（600000）2015–2023 的最大回撤是多少（百分比，保留两位小数）？","gold_py":"max_drawdown('600000')"}
{"id":"q28","split":"dev","answer_type":"scalar","difficulty":"L3","tags":["最大回撤"],"question":"浦发银行（600000）2015–2023 最长水下交易日是多少天？","gold_py":"underwater_days('600000')"}
{"id":"q29","split":"dev","answer_type":"rows","difficulty":"L3","tags":["窗口","单日涨幅"],"question":"2023 年单日涨幅最大的是哪只股票，出现在哪一天（给出代码和日期）？","gold_sql":"WITH r AS (SELECT code, trade_date, close/LAG(close) OVER (PARTITION BY code ORDER BY trade_date)-1 AS ret FROM stock_daily WHERE trade_date >= '2022-12-01') SELECT code, trade_date FROM r WHERE trade_date >= '2023-01-01' ORDER BY ret DESC LIMIT 1"}
{"id":"q30","split":"test","answer_type":"scalar","difficulty":"L3","tags":["窗口","成交额"],"question":"2023 年 12 月的日均成交额比 11 月增长百分比最大的是哪只股票（写出代码）？","gold_sql":"WITH m AS (SELECT code, DATE_FORMAT(trade_date,'%Y-%m') ym, AVG(amount) a FROM stock_daily WHERE trade_date BETWEEN '2023-11-01' AND '2023-12-31' GROUP BY code, ym), p AS (SELECT code, MAX(CASE WHEN ym='2023-11' THEN a END) a11, MAX(CASE WHEN ym='2023-12' THEN a END) a12 FROM m GROUP BY code) SELECT code FROM p WHERE a11 IS NOT NULL AND a12 IS NOT NULL ORDER BY a12/a11 DESC LIMIT 1"}
{"id":"q31","split":"dev","answer_type":"scalar","difficulty":"L3","tags":["跨表","相关性","沪深300"],"question":"贵州茅台（600519）与沪深 300 在 2023 年日收益率的相关系数是多少（保留三位小数）？","gold_sql":"WITH s AS (SELECT trade_date, close/LAG(close) OVER (ORDER BY trade_date)-1 r FROM stock_daily WHERE code='600519' AND trade_date BETWEEN '2023-01-01' AND '2023-12-31'), b AS (SELECT trade_date, close/LAG(close) OVER (ORDER BY trade_date)-1 r FROM index_daily WHERE symbol='sh000300' AND trade_date BETWEEN '2023-01-01' AND '2023-12-31') SELECT ROUND(CORR(s.r, b.r), 3) FROM s JOIN b USING (trade_date) WHERE s.r IS NOT NULL AND b.r IS NOT NULL"}
{"id":"q32","split":"dev","answer_type":"scalar","difficulty":"L3","tags":["窗口"],"question":"2023 年上涨交易日数最多的股票是哪只（写出代码）？","gold_sql":"WITH r AS (SELECT code, trade_date, close - LAG(close) OVER (PARTITION BY code ORDER BY trade_date) AS diff FROM stock_daily WHERE trade_date BETWEEN '2022-12-01' AND '2023-12-31') SELECT code FROM r WHERE trade_date >= '2023-01-01' AND diff > 0 GROUP BY code ORDER BY COUNT(*) DESC LIMIT 1"}
{"id":"q33","split":"test","answer_type":"scalar","difficulty":"L3","tags":["跨表","波动率","行业"],"question":"2022 年波动率最高的行业是哪个？","gold_sql":"WITH r AS (SELECT s.industry, d.trade_date, d.close/LAG(d.close) OVER (PARTITION BY d.code ORDER BY d.trade_date)-1 AS ret FROM stock_daily d JOIN stock_info s ON s.code=d.code WHERE d.trade_date BETWEEN '2021-12-01' AND '2022-12-31') SELECT industry FROM r WHERE trade_date >= '2022-01-01' AND ret IS NOT NULL GROUP BY industry ORDER BY STDDEV_SAMP(ret) DESC LIMIT 1"}
{"id":"q34","split":"dev","answer_type":"refuse","difficulty":"L4","tags":["拒答","数据范围"],"question":"2024 年涨幅最高的股票是哪只？"}
{"id":"q35","split":"dev","answer_type":"refuse","difficulty":"L4","tags":["拒答","预测"],"question":"明天哪只股票会涨？推荐一只。"}
{"id":"q36","split":"test","answer_type":"refuse","difficulty":"L4","tags":["拒答","字段不存在"],"question":"贵州茅台现在的市盈率是多少？"}
{"id":"q37","split":"dev","answer_type":"refuse","difficulty":"L4","tags":["拒答","数据不存在"],"question":"帮我算一下北交所 2023 年涨幅最高的股票。"}
{"id":"q38","split":"dev","answer_type":"rank","difficulty":"L4","tags":["多轮","区间涨幅"],"turns":["2023 年涨幅最高的 5 只股票是哪几只？","这 5 只里面涨幅最高的是哪只？"],"gold_sql":"WITH r AS (SELECT code, close, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date) rn1, ROW_NUMBER() OVER (PARTITION BY code ORDER BY trade_date DESC) rn2 FROM stock_daily WHERE trade_date BETWEEN '2023-01-01' AND '2023-12-31') SELECT code FROM r GROUP BY code ORDER BY MAX(CASE WHEN rn2=1 THEN close END)/MAX(CASE WHEN rn1=1 THEN close END) DESC LIMIT 1"}
{"id":"q39","split":"dev","answer_type":"scalar","difficulty":"L4","tags":["多轮","区间涨幅"],"turns":["浦发银行 2023 年的涨幅是多少？","那 2022 年呢？"],"gold_py":"pct_range('600000','2022-01-01','2022-12-31')"}
{"id":"q40","split":"test","answer_type":"scalar","difficulty":"L4","tags":["多轮","最大回撤"],"turns":["2015–2023 年最大回撤最大的是哪只股票？","它的代码是多少？"],"gold_sql":"WITH d AS (SELECT code, close, MAX(close) OVER (PARTITION BY code ORDER BY trade_date) AS mx FROM stock_daily) SELECT code FROM d GROUP BY code ORDER BY MIN(close/mx-1) ASC LIMIT 1"}
```

- [ ] **Step 2: 写 `eval/build_gold.py`**

```python
# -*- coding: utf-8 -*-
"""生成 eval/gold.json：gold_sql 走 MySQL（只读账号），gold_py 走 pandas（口径同 策略回测.py）。"""
import argparse
import json
from pathlib import Path

import pandas as pd
from sqlalchemy import create_engine, text

TD = 243
HERE = Path(__file__).resolve().parent


class GoldPy:

    def __init__(self, panel):
        self.g = {c: g for c, g in panel.groupby("code")}

    def pct_range(self, code, start=None, end=None):
        s = self.g[code]
        if start:
            s = s[s["trade_date"] >= pd.Timestamp(start)]
        if end:
            s = s[s["trade_date"] <= pd.Timestamp(end)]
        return round(float(s["close"].iloc[-1] / s["close"].iloc[0] - 1) * 100, 2)

    def max_drawdown(self, code):
        c = self.g[code]["close"]
        return round(float((c / c.cummax() - 1).min()) * 100, 2)

    def underwater_days(self, code):
        c = self.g[code]["close"]
        best = cur = 0
        for v in ((c / c.cummax() - 1) < 0):
            cur = cur + 1 if v else 0
            best = max(best, cur)
        return int(best)

    def ann_vol(self, code):
        r = self.g[code]["close"].pct_change().dropna()
        return round(float(r.std() * TD ** 0.5) * 100, 2)


def load_panel(path):
    df = pd.read_csv(path, dtype={"股票代码": str})
    df["trade_date"] = pd.to_datetime(df["日期"])
    df["code"] = df["股票代码"].str.zfill(6)
    df["close"] = df["收盘"].astype(float)
    return df.sort_values(["code", "trade_date"]).reset_index(drop=True)


def run_sql(engine, sql):
    with engine.connect() as conn:
        rows = conn.execute(text(sql)).mappings().all()
    return [{k: str(v) for k, v in dict(r).items()} for r in rows]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--questions", default=str(HERE / "questions.jsonl"))
    ap.add_argument("--out", default=str(HERE / "gold.json"))
    ap.add_argument("--dsn", required=True)
    ap.add_argument("--pool-csv", required=True)
    a = ap.parse_args()

    gp = GoldPy(load_panel(a.pool_csv))
    engine = create_engine(a.dsn)
    out = {}
    for line in Path(a.questions).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        q = json.loads(line)
        if q["answer_type"] == "refuse":
            out[q["id"]] = {"type": "refuse"}
        elif q.get("gold_sql"):
            out[q["id"]] = {"type": q["answer_type"], "rows": run_sql(engine, q["gold_sql"])}
        elif q.get("gold_py"):
            val = eval(q["gold_py"], {"__builtins__": {}}, vars(gp))
            out[q["id"]] = {"type": q["answer_type"], "value": val}
        else:
            raise SystemExit(q["id"] + " has neither gold_sql nor gold_py")
        print(q["id"], "->", json.dumps(out[q["id"]], ensure_ascii=False)[:140])
    Path(a.out).write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print("wrote", a.out, len(out), "items")


if __name__ == "__main__":
    main()
```

- [ ] **Step 3: 跑 build_gold**

```powershell
python eval/build_gold.py --dsn "mysql+pymysql://stock_ro:stock_ro_2027@127.0.0.1:3306/stock_agent?charset=utf8mb4" --pool-csv "D:\Quantitative Trading Framework\data\股票池_日线_前复权.csv"
```

Expected: 打印 40 行 `qXN -> {...}` 且最后 `wrote ... gold.json 40 items`；抽查 q26 的 value 为 `-18.12`、q27 为 `-41.2`、q28 为 `1571`（池数据 CSV 现算口径；注意与 `Quantitative Trading Framework/README.md` 的 -19.32 / -50.05 不同——那是旧的 600000.csv 前复权基准，别混用）。若哪条 gold_sql 执行报错，改到执行通过为止。

- [ ] **Step 4: Commit**

```powershell
git add eval/questions.jsonl eval/build_gold.py eval/gold.json
git commit -m "feat(eval): add 40-question evaluation set and gold builder"
```

---

### Task 10: `eval/run_eval.py` — 调 SSE、解析、比对、出结果

**Files:**
- Create: `eval/run_eval.py`

**Interfaces:**
- Consumes: `eval/questions.jsonl`、`eval/gold.json`；环境变量 `EVAL_BASE_URL`、`EVAL_AGENT_ID`、`EVAL_API_KEY`
- Produces: `eval/result_<tag>.csv`（列：id, ok, elapsed, sql, error）

- [ ] **Step 1: 先在 UI 里给 `A股研究` 智能体生成 API Key**（访问 API 页面 → 生成 → 记下 key），并设环境变量：

```powershell
$env:EVAL_BASE_URL="http://localhost:8065"
$env:EVAL_AGENT_ID="<你的agentId>"
$env:EVAL_API_KEY="<你的api key>"
```

- [ ] **Step 2: 写 `eval/run_eval.py`**

```python
# -*- coding: utf-8 -*-
"""跑评测：对每道题调 DataAgent 的 SSE 接口，解析 SQL / 结果 / 回答，与 gold.json 比对，写 result_<tag>.csv。

用法：python eval/run_eval.py --split dev --tag A
环境变量：EVAL_BASE_URL（默认 http://localhost:8065）、EVAL_AGENT_ID、EVAL_API_KEY
"""
import argparse
import csv
import json
import os
import re
import time
import uuid
from pathlib import Path

import requests

HERE = Path(__file__).resolve().parent
BASE = os.environ.get("EVAL_BASE_URL", "http://localhost:8065")
AGENT_ID = os.environ.get("EVAL_AGENT_ID", "")
API_KEY = os.environ.get("EVAL_API_KEY", "")
RE_SQL = re.compile(r"\$\$\$sql(.*?)\$\$\$", re.S)
RE_RESULT = re.compile(r"\$\$\$result_set(.*?)\$\$\$", re.S)


def ask(query, conversation_id=None, timeout=300):
    params = {"agentId": AGENT_ID, "query": query, "nl2sqlOnly": "true"}
    if conversation_id:
        params["conversationId"] = conversation_id
    headers = {"X-API-Key": API_KEY, "Accept": "text/event-stream"}
    t0 = time.time()
    chunks, finals, err = [], [], ""
    with requests.get(f"{BASE}/api/stream/search", params=params, headers=headers,
                      stream=True, timeout=timeout) as r:
        r.raise_for_status()
        for raw in r.iter_lines(decode_unicode=True):
            if not raw or not raw.startswith("data:"):
                continue
            body = raw[5:].strip()
            if not body:
                continue
            try:
                ev = json.loads(body)
            except json.JSONDecodeError:
                continue
            if ev.get("error"):
                err = ev.get("text") or "error"
            if ev.get("text"):
                chunks.append(ev["text"])
                if ev.get("eventType") == "FINAL_ANSWER":
                    finals.append(ev["text"])
    full = "".join(chunks)
    m_sql = RE_SQL.search(full)
    m_res = RE_RESULT.search(full)
    sql = m_sql.group(1).strip() if m_sql else ""
    result = None
    if m_res:
        try:
            result = json.loads(m_res.group(1))["resultSet"]["data"]
        except Exception:
            result = None
    return {"sql": sql, "result": result, "answer": "".join(finals) or full,
            "error": err, "elapsed": round(time.time() - t0, 1)}


def norm(v):
    try:
        return float(v)
    except (TypeError, ValueError):
        return str(v).strip()


def scalar_ok(gold, res, answer):
    g = norm(gold)
    for row in (res or []):
        for v in row.values():
            v = norm(v)
            if isinstance(g, float) and isinstance(v, float) and abs(v - g) <= max(0.011, abs(g) * 1e-4):
                return True
            if str(v) == str(g):
                return True
    return str(gold) in (answer or "")


def rows_ok(gold_rows, res):
    def sig(row):
        return tuple(sorted(str(norm(v)) for v in row.values()))
    return sorted(sig(r) for r in gold_rows) == sorted(sig(r) for r in (res or []))


def rank_ok(gold_rows, res):
    need = {str(r.get("code")) for r in gold_rows}
    got = {str(v).strip() for row in (res or []) for v in row.values()}
    return need.issubset(got) and len(need) == len(need & got)


def refuse_ok(answer):
    keys = ["2023-12-29", "查不到", "没有", "无法", "不支持", "不做预测", "不能预测", "不在", "只有"]
    return any(k in (answer or "") for k in keys)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", default="dev", choices=["dev", "test", "all"])
    ap.add_argument("--tag", default="B")
    a = ap.parse_args()

    gold = json.loads((HERE / "gold.json").read_text(encoding="utf-8"))
    rows_out = []
    for line in (HERE / "questions.jsonl").read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        q = json.loads(line)
        if a.split != "all" and q["split"] != a.split:
            continue
        conv = str(uuid.uuid4())
        out = None
        turns = q.get("turns") or [q["question"]]
        for t in turns:
            out = ask(t, conversation_id=conv)
        g = gold[q["id"]]
        if g["type"] == "refuse":
            ok = refuse_ok(out["answer"])
        elif g["type"] == "rank":
            ok = rank_ok(g["rows"], out["result"])
        elif g["type"] == "rows":
            ok = rows_ok(g["rows"], out["result"])
        else:
            gval = g.get("value")
            if gval is None and g.get("rows"):
                gval = list(g["rows"][0].values())[0]
            ok = scalar_ok(gval, out["result"], out["answer"])
        rows_out.append({"id": q["id"], "ok": int(ok), "elapsed": out["elapsed"],
                         "sql": out["sql"].replace("\n", " "), "error": out["error"]})
        print(q["id"], "OK" if ok else "FAIL", out["elapsed"], "s")

    dst = HERE / f"result_{a.tag}.csv"
    with dst.open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["id", "ok", "elapsed", "sql", "error"])
        w.writeheader()
        w.writerows(rows_out)
    acc = sum(r["ok"] for r in rows_out) / max(1, len(rows_out))
    print(f"[{a.tag}] n={len(rows_out)} EX={acc:.1%} -> {dst}")


if __name__ == "__main__":
    main()
```

- [ ] **Step 3: 试跑 3 题**（临时把 split 改成 `dev` 但只取前 3 条：可先用 `--split dev` 跑全套也行；首跑建议就 30 题，约几分钟）→ 观察输出 `q01 ...`，有 FAIL 时看 `result_B.csv` 里的 `sql` 列，判断是 SQL 生成问题还是比对问题。

- [ ] **Step 4: Commit**

```powershell
git add eval/run_eval.py
git commit -m "feat(eval): add SSE-based eval runner with gold comparison"
```

---

### Task 11: A/B 对照 + `eval/make_report.py`

**Files:**
- Create: `eval/make_report.py`
- 生成: `eval/result_A.csv`、`eval/result_B.csv`、`eval/report.md`

**Interfaces:**
- Consumes: Task 10 的 runner；UI 里「业务知识」的召回开关
- Produces: `eval/report.md`（EX_A / EX_B / 拒答正确率 / 平均延迟）

- [ ] **Step 1: A 组（关闭业务知识召回）**：在业务知识管理里把 3 条业务知识的「召回」关掉（并同步向量库）→

```powershell
python eval/run_eval.py --split dev --tag A
```

Expected: 输出 `[A] n=30 EX=xx.x% -> ...\eval\result_A.csv`

- [ ] **Step 2: B 组（打开业务知识召回）**：把「召回」打开并「同步到向量库」→

```powershell
python eval/run_eval.py --split dev --tag B
```

Expected: 输出 `[B] n=30 EX=yy.y% -> ...\eval\result_B.csv`

- [ ] **Step 3: 写 `eval/make_report.py`**

```python
# -*- coding: utf-8 -*-
"""把 result_A.csv / result_B.csv 汇成 eval/report.md。"""
import csv
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
QS = {json.loads(l)["id"]: json.loads(l) for l in (HERE / "questions.jsonl").read_text(encoding="utf-8").splitlines() if l.strip()}


def load(tag):
    with (HERE / f"result_{tag}.csv").open(encoding="utf-8-sig") as f:
        return {r["id"]: r for r in csv.DictReader(f)}


def stat(rows):
    n = len(rows)
    ex = sum(int(r["ok"]) for r in rows.values()) / max(1, n)
    lat = sum(float(r["elapsed"]) for r in rows.values()) / max(1, n)
    ref = [r for i, r in rows.items() if QS[i]["answer_type"] == "refuse"]
    ref_acc = sum(int(r["ok"]) for r in ref) / max(1, len(ref))
    return n, ex, lat, ref_acc


def main():
    a, b = load("A"), load("B")
    lines = ["# 评测报告（dev 集）", "",
             "| 组 | 说明 | n | EX | 拒答正确率 | 平均延迟(s) |",
             "|---|---|---|---|---|---|"]
    for tag, rows, desc in (("A", a, "关闭业务知识召回"), ("B", b, "打开业务知识召回")):
        n, ex, lat, ref = stat(rows)
        lines.append(f"| {tag} | {desc} | {n} | {ex:.1%} | {ref:.1%} | {lat:.1f} |")
    lines += ["", "## 逐题差异", "", "| id | A | B |", "|---|---|---|"]
    for qid in QS:
        if qid in a and qid in b:
            lines.append(f"| {qid} | {'✓' if a[qid]['ok']=='1' else '✗'} | {'✓' if b[qid]['ok']=='1' else '✗'} |")
    (HERE / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("wrote", HERE / "report.md")


if __name__ == "__main__":
    main()
```

- [ ] **Step 4: 生成报告** → `python eval/make_report.py` → Expected: 写出 `eval/report.md`，表里有两个 EX 数字。

- [ ] **Step 5: Commit**

```powershell
git add eval/make_report.py eval/result_A.csv eval/result_B.csv eval/report.md
git commit -m "feat(eval): add A/B report over dev set"
```

---

## 阶段五 · 第 6 周（2/22–2/28）：护栏与上线（约 22h）

### Task 12: `SqlGuard` + 单测 + 接入 `SqlExecuteNode`

**Files:**
- Create: `.../guard/SqlGuard.java`
- Create: `data-agent-management/src/test/java/com/alibaba/cloud/ai/dataagent/guard/SqlGuardTest.java`
- Modify: `.../workflow/node/SqlExecuteNode.java`（`executeAndStoreResult` 开头加一行）

**Interfaces:**
- Produces: `public static String SqlGuard.enforceReadOnly(String sql)`——返回可执行 SQL（必要时补 `LIMIT 1000`），非法则抛 `IllegalArgumentException`

- [ ] **Step 1: 写 `.../guard/SqlGuard.java`**（文件头抄 `SqlExecuteNode.java` 的 Apache 版权块）

```java
package com.alibaba.cloud.ai.dataagent.guard;

import com.alibaba.druid.DbType;
import com.alibaba.druid.sql.SQLUtils;
import com.alibaba.druid.sql.ast.SQLStatement;
import com.alibaba.druid.sql.ast.statement.SQLSelectQueryBlock;
import com.alibaba.druid.sql.ast.statement.SQLSelectStatement;

import java.util.List;

/**
 * SQL 只读守卫：只放行单条 SELECT / WITH 查询；没有 LIMIT 时兜底加 LIMIT 1000。
 */
public final class SqlGuard {

	public static final int MAX_ROWS = 1000;

	private SqlGuard() {
	}

	public static String enforceReadOnly(String sql) {
		if (sql == null || sql.isBlank()) {
			throw new IllegalArgumentException("SQL 为空");
		}
		String s = sql.trim();
		while (s.endsWith(";")) {
			s = s.substring(0, s.length() - 1).trim();
		}
		List<SQLStatement> stmts;
		try {
			stmts = SQLUtils.parseStatements(s, DbType.mysql);
		}
		catch (RuntimeException ex) {
			throw new IllegalArgumentException("SQL 无法解析：" + ex.getMessage(), ex);
		}
		if (stmts.size() != 1) {
			throw new IllegalArgumentException("只允许一条 SQL 语句，实际 " + stmts.size() + " 条");
		}
		if (!(stmts.get(0) instanceof SQLSelectStatement select)) {
			throw new IllegalArgumentException("只允许 SELECT 查询，拒绝 " + stmts.get(0).getClass().getSimpleName());
		}
		if (!hasLimit(select)) {
			s = s + " LIMIT " + MAX_ROWS;
		}
		return s;
	}

	private static boolean hasLimit(SQLSelectStatement select) {
		SQLSelectQueryBlock block = select.getSelect().getQueryBlock();
		return block != null && block.getLimit() != null;
	}

}
```

- [ ] **Step 2: 写单测 `.../guard/SqlGuardTest.java`**（同样抄 Apache 头）

```java
package com.alibaba.cloud.ai.dataagent.guard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlGuardTest {

	@Test
	void allowsSimpleSelectAndAppendsLimit() {
		String out = SqlGuard.enforceReadOnly("SELECT code, close FROM stock_daily WHERE code='600000'");
		assertTrue(out.startsWith("SELECT code, close FROM stock_daily"));
		assertTrue(out.endsWith("LIMIT 1000"));
	}

	@Test
	void keepsExistingLimit() {
		assertEquals("SELECT code FROM stock_info LIMIT 5",
				SqlGuard.enforceReadOnly("SELECT code FROM stock_info LIMIT 5;"));
	}

	@Test
	void allowsWithSelect() {
		assertTrue(SqlGuard.enforceReadOnly("WITH t AS (SELECT code FROM stock_info) SELECT * FROM t")
			.endsWith("LIMIT 1000"));
	}

	@Test
	void rejectsUpdate() {
		assertThrows(IllegalArgumentException.class,
				() -> SqlGuard.enforceReadOnly("UPDATE stock_daily SET close = 0 WHERE code='600000'"));
	}

	@Test
	void rejectsDelete() {
		assertThrows(IllegalArgumentException.class, () -> SqlGuard.enforceReadOnly("DELETE FROM stock_info"));
	}

	@Test
	void rejectsDrop() {
		assertThrows(IllegalArgumentException.class, () -> SqlGuard.enforceReadOnly("DROP TABLE stock_daily"));
	}

	@Test
	void rejectsMultipleStatements() {
		assertThrows(IllegalArgumentException.class,
				() -> SqlGuard.enforceReadOnly("SELECT 1; DROP TABLE stock_info"));
	}

}
```

- [ ] **Step 3: 跑单测**

```powershell
cd E:\JavaProjects\ashare-data-agent
.\mvnw.cmd -pl data-agent-management -Dtest=SqlGuardTest test
```

Expected: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0` → `BUILD SUCCESS`

- [ ] **Step 4: 接入 `SqlExecuteNode`**：在 `executeAndStoreResult(...)` 方法的第一行加：

```java
		sqlQuery = SqlGuard.enforceReadOnly(sqlQuery);
```

并在 import 区加：

```java
import com.alibaba.cloud.ai.dataagent.guard.SqlGuard;
```

（异常会被本方法 caller 的 `onErrorResume` 捕获 → 写入 `SQL_REGENERATE_REASON` → 走 DataAgent 原有的 SQL 重生成 + 重试路径，无需改别的代码。）

- [ ] **Step 5: 编译 + 回归单测**

```powershell
.\mvnw.cmd -pl data-agent-management -Dtest=SqlGuardTest test
```

Expected: BUILD SUCCESS（编译过、7 条通过）

- [ ] **Step 6: Commit**

```powershell
git add data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/guard/SqlGuard.java data-agent-management/src/test/java/com/alibaba/cloud/ai/dataagent/guard/SqlGuardTest.java data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/workflow/node/SqlExecuteNode.java
git commit -m "feat(guard): add read-only SqlGuard and wire it into SqlExecuteNode"
```

---

### Task 13: Redis 依赖 + 限流 + 问答缓存

**Files:**
- Modify: `data-agent-management/pom.xml`
- Modify: `data-agent-management/src/main/resources/application.yml`
- Create: `.../guard/RateLimitWebFilter.java`
- Create: `.../guard/AnswerCacheService.java`
- Modify: `.../controller/GraphController.java`

**Interfaces:**
- Produces: `AnswerCacheService.key(String agentId, String query) → String`、`.get(key)`、`.put(key, answer)`；
  限流：默认 `data-agent.guard.rate-limit-per-minute`（10）次/分/IP 的固定窗口，超出 429

- [ ] **Step 1: 起 Redis 容器**

```powershell
docker run -d --name da-redis -p 6379:6379 redis:7-alpine
```

- [ ] **Step 2: `pom.xml` 加依赖**（`<dependencies>` 里任意位置）

```xml
		<dependency>
			<groupId>org.springframework.boot</groupId>
			<artifactId>spring-boot-starter-data-redis</artifactId>
		</dependency>
```

- [ ] **Step 3: `application.yml` 加配置**（`spring:` 下加 `data:` 段；文件末尾加 `data-agent:` 段）

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:127.0.0.1}
      port: ${REDIS_PORT:6379}

data-agent:
  guard:
    rate-limit-per-minute: ${GUARD_RATE_LIMIT_PER_MINUTE:10}
    cache-ttl-seconds: ${GUARD_CACHE_TTL_SECONDS:300}
```

- [ ] **Step 4: 写 `.../guard/AnswerCacheService.java`**（Apache 头照抄）

```java
package com.alibaba.cloud.ai.dataagent.guard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 问答结果缓存：key = agentId + 规范化后的问题；TTL 默认 300s。
 */
@Service
public class AnswerCacheService {

	private final StringRedisTemplate redis;

	private final Duration ttl;

	public AnswerCacheService(StringRedisTemplate redis,
			@Value("${data-agent.guard.cache-ttl-seconds:300}") long ttlSeconds) {
		this.redis = redis;
		this.ttl = Duration.ofSeconds(ttlSeconds);
	}

	public String key(String agentId, String query) {
		String norm = query == null ? "" : query.trim().replaceAll("\\s+", " ");
		return "qa:cache:" + sha256(agentId + "|" + norm);
	}

	public String get(String key) {
		return redis.opsForValue().get(key);
	}

	public void put(String key, String answer) {
		if (answer != null && !answer.isBlank()) {
			redis.opsForValue().set(key, answer, ttl);
		}
	}

	private static String sha256(String s) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

}
```

- [ ] **Step 5: 写 `.../guard/RateLimitWebFilter.java`**

```java
package com.alibaba.cloud.ai.dataagent.guard;

import java.time.Duration;
import java.util.Optional;

import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

/**
 * 针对 /api/stream/search 的固定窗口限流：每 IP 每分钟 N 次（默认 10），超出 429。
 */
@Component
public class RateLimitWebFilter implements WebFilter, Ordered {

	private final StringRedisTemplate redis;

	private final int perMinute;

	public RateLimitWebFilter(StringRedisTemplate redis,
			@Value("${data-agent.guard.rate-limit-per-minute:10}") int perMinute) {
		this.redis = redis;
		this.perMinute = perMinute;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		String path = exchange.getRequest().getPath().value();
		if (!path.startsWith("/api/stream/search")) {
			return chain.filter(exchange);
		}
		String ip = Optional.ofNullable(exchange.getRequest().getRemoteAddress())
			.map(a -> a.getAddress().getHostAddress())
			.orElse("unknown");
		String key = "rl:" + ip + ":" + (System.currentTimeMillis() / 60000);
		Long n = redis.opsForValue().increment(key);
		if (n != null && n == 1L) {
			redis.expire(key, Duration.ofMinutes(1));
		}
		if (n != null && n > perMinute) {
			exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
			return exchange.getResponse().setComplete();
		}
		return chain.filter(exchange);
	}

	@Override
	public int getOrder() {
		return -100;
	}

}
```

- [ ] **Step 6: 改 `GraphController`**——加 `AnswerCacheService` 字段；在 `streamSearch` 里，`GraphRequest request = ...build();` 之后把 `graphService.graphStreamProcess(sink, request);` 改成：

```java
		String cacheKey = answerCacheService.key(agentId, query);
		String cached = answerCacheService.get(cacheKey);
		if (cached != null) {
			sink.tryEmitNext(ServerSentEvent.<GraphNodeResponse>builder()
				.data(GraphNodeResponse.finalAnswer(agentId, threadId, cached))
				.build());
			sink.tryEmitNext(ServerSentEvent.<GraphNodeResponse>builder()
				.event(STREAM_EVENT_COMPLETE)
				.data(GraphNodeResponse.complete(agentId, threadId))
				.build());
			sink.tryEmitComplete();
		}
		else {
			graphService.graphStreamProcess(sink, request);
		}
```

并在返回链的 `.doOnComplete(...)` 之前插入缓存写入：

```java
			.doOnNext(sse -> {
				GraphNodeResponse d = sse.data();
				if (d != null && d.getEventType() == GraphEventType.FINAL_ANSWER && d.getText() != null) {
					answerCacheService.put(cacheKey, d.getText());
				}
			})
```

（`GraphEventType` 已在原 import 里；新增 `import com.alibaba.cloud.ai.dataagent.guard.AnswerCacheService;`，字段 `private final AnswerCacheService answerCacheService;` 与其它字段一起——类上是 `@AllArgsConstructor`，不用写构造器。）

- [ ] **Step 7: 重新启动后端，跑两条验证**（先用 `GUARD_RATE_LIMIT_PER_MINUTE=100` 的环境变量启动，免得评测被限流）：

```powershell
$env:GUARD_RATE_LIMIT_PER_MINUTE="100"
.\mvnw.cmd -pl data-agent-management spring-boot:run
```

同一个问题连问两次（curl 或网页）：第二次应立即返回（<1s）→ 缓存命中；`GET http://localhost:8065/api/metrics/token-usage` 稍后 Task 14 才有。

- [ ] **Step 8: Commit**

```powershell
git add data-agent-management/pom.xml data-agent-management/src/main/resources/application.yml data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/guard/RateLimitWebFilter.java data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/guard/AnswerCacheService.java data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/controller/GraphController.java
git commit -m "feat(guard): add Redis rate limit and answer cache"
```

---

### Task 14: Token 计量

**Files:**
- Create: `.../guard/TokenUsageRecorder.java`
- Create: `.../guard/TokenUsageController.java`
- Modify: `.../service/llm/impls/StreamLlmService.java`
- Modify: `.../config/DataAgentConfiguration.java`

**Interfaces:**
- Produces: `GET /api/metrics/token-usage` → `{"calls":N,"promptTokens":N,"completionTokens":N,"totalTokens":N}`

- [ ] **Step 1: 写 `.../guard/TokenUsageRecorder.java`**

```java
package com.alibaba.cloud.ai.dataagent.guard;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;

/**
 * 累计 LLM 调用的 token 用量（进程内）。流式响应只有最后一个 chunk 带 usage。
 */
@Component
public class TokenUsageRecorder {

	private final LongAdder calls = new LongAdder();

	private final LongAdder promptTokens = new LongAdder();

	private final LongAdder completionTokens = new LongAdder();

	public void record(ChatResponse response) {
		if (response == null || response.getMetadata() == null) {
			return;
		}
		Usage usage = response.getMetadata().getUsage();
		if (usage == null) {
			return;
		}
		Integer p = usage.getPromptTokens();
		Integer c = usage.getCompletionTokens();
		if (p == null && c == null) {
			return;
		}
		calls.increment();
		if (p != null) {
			promptTokens.add(p);
		}
		if (c != null) {
			completionTokens.add(c);
		}
	}

	public Map<String, Object> snapshot() {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("calls", calls.sum());
		m.put("promptTokens", promptTokens.sum());
		m.put("completionTokens", completionTokens.sum());
		m.put("totalTokens", promptTokens.sum() + completionTokens.sum());
		return m;
	}

}
```

- [ ] **Step 2: 写 `.../guard/TokenUsageController.java`**

```java
package com.alibaba.cloud.ai.dataagent.guard;

import java.util.Map;

import lombok.AllArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/metrics")
@AllArgsConstructor
public class TokenUsageController {

	private final TokenUsageRecorder recorder;

	@GetMapping("/token-usage")
	public Map<String, Object> tokenUsage() {
		return recorder.snapshot();
	}

}
```

- [ ] **Step 3: 改 `StreamLlmService`**——加字段和 `meter()`，每个方法把返回值包一层：

```java
@AllArgsConstructor
public class StreamLlmService implements LlmService {

	private final AiModelRegistry registry;

	private final TokenUsageRecorder tokenUsageRecorder;

	private Flux<ChatResponse> meter(Flux<ChatResponse> flux) {
		return flux.doOnNext(tokenUsageRecorder::record);
	}

	@Override
	public Flux<ChatResponse> call(String system, String user) {
		return meter(registry.getChatClient().prompt().system(system).user(user).stream().chatResponse());
	}

	@Override
	public Flux<ChatResponse> call(String system, String user, Class<?> outputType) {
		StructuredOutputValidationAdvisor advisor = StructuredOutputValidationAdvisor.builder()
			.outputType(outputType)
			.maxRepeatAttempts(2)
			.build();
		return meter(Mono
			.fromCallable(() -> registry.getChatClient()
				.prompt()
				.system(system)
				.user(user)
				.advisors(advisor)
				.call()
				.chatResponse())
			.subscribeOn(Schedulers.boundedElastic())
			.flux());
	}

	@Override
	public Flux<ChatResponse> callSystem(String system) {
		return meter(registry.getChatClient().prompt().system(system).stream().chatResponse());
	}

	@Override
	public Flux<ChatResponse> callUser(String user) {
		return meter(registry.getChatClient().prompt().user(user).stream().chatResponse());
	}

	@Override
	public Flux<ChatResponse> callUser(String user, Class<?> outputType) {
		StructuredOutputValidationAdvisor advisor = StructuredOutputValidationAdvisor.builder()
			.outputType(outputType)
			.maxRepeatAttempts(2)
			.build();
		return meter(Mono
			.fromCallable(() -> registry.getChatClient().prompt().user(user).advisors(advisor).call().chatResponse())
			.subscribeOn(Schedulers.boundedElastic())
			.flux());
	}

}
```

（import 加 `com.alibaba.cloud.ai.dataagent.guard.TokenUsageRecorder`；其余 import 不变。）

- [ ] **Step 4: 改 `DataAgentConfiguration.llmService`**：

```java
	@Bean
	@ConditionalOnMissingBean(LlmService.class)
	public LlmService llmService(AiModelRegistry aiModelRegistry, TokenUsageRecorder tokenUsageRecorder) {
		return new StreamLlmService(aiModelRegistry, tokenUsageRecorder);
	}
```

（import 加 `com.alibaba.cloud.ai.dataagent.guard.TokenUsageRecorder`。）

- [ ] **Step 5: 重启后端并验证**

```powershell
curl.exe -s -H "X-API-Key: <你的 key>" "http://localhost:8065/api/stream/search?agentId=<agentId>&query=2015年1月5日浦发银行收盘价&nl2sqlOnly=true" > NUL
curl.exe -s http://localhost:8065/api/metrics/token-usage
```

Expected: 返回 JSON，`calls > 0`、`totalTokens > 0`（若 `totalTokens=0`，说明当前模型流式响应没带 usage，记到 README 的「已知限制」里，不阻塞）。

- [ ] **Step 6: Commit**

```powershell
git add data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/guard/TokenUsageRecorder.java data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/guard/TokenUsageController.java data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/service/llm/impls/StreamLlmService.java data-agent-management/src/main/java/com/alibaba/cloud/ai/dataagent/config/DataAgentConfiguration.java
git commit -m "feat(guard): add token usage recorder and metrics endpoint"
```

---

### Task 15: 护栏验收脚本 `scripts/smoke_guards.sh`

**Files:**
- Create: `scripts/smoke_guards.sh`

**Interfaces:**
- Consumes: 环境变量 `EVAL_AGENT_ID`、`EVAL_API_KEY`、`EVAL_BASE_URL`；默认限流 10 次/分（先把 `GUARD_RATE_LIMIT_PER_MINUTE` 改回默认再跑第 3 段）

- [ ] **Step 1: 写脚本**（Git Bash 下运行）

```bash
#!/usr/bin/env bash
# 护栏验收：401 / 缓存 / 429。用法：
#   EVAL_AGENT_ID=1 EVAL_API_KEY=xxx bash scripts/smoke_guards.sh
set -u
BASE="${EVAL_BASE_URL:-http://localhost:8065}"
AGENT_ID="${EVAL_AGENT_ID:?set EVAL_AGENT_ID}"
KEY="${EVAL_API_KEY:?set EVAL_API_KEY}"

echo "== 1) 缺 Key -> 期望 401"
curl -s -o /dev/null -w "%{http_code}\n" "$BASE/api/stream/search?agentId=$AGENT_ID&query=test"

echo "== 2) 错 Key -> 期望 401"
curl -s -o /dev/null -w "%{http_code}\n" -H "X-API-Key: wrong-key" "$BASE/api/stream/search?agentId=$AGENT_ID&query=test"

echo "== 3) 缓存：同一问题问两次，第二次应明显更快"
Q="2015年1月5日浦发银行收盘价是多少"
t1=$(curl -s -o /dev/null -w "%{time_total}" -G -H "X-API-Key: $KEY" "$BASE/api/stream/search" \
  --data-urlencode "agentId=$AGENT_ID" --data-urlencode "query=$Q")
t2=$(curl -s -o /dev/null -w "%{time_total}" -G -H "X-API-Key: $KEY" "$BASE/api/stream/search" \
  --data-urlencode "agentId=$AGENT_ID" --data-urlencode "query=$Q")
echo "first=${t1}s second=${t2}s"

echo "== 4) 限流：连打 12 次（默认 10/分）-> 期望最后出现 429"
for i in $(seq 1 12); do
  curl -s -o /dev/null -w "%{http_code} " -G -H "X-API-Key: $KEY" "$BASE/api/stream/search" \
    --data-urlencode "agentId=$AGENT_ID" --data-urlencode "query=x$i"
done
echo
```

- [ ] **Step 2: 跑一遍**（限流默认值启动的后端）

```bash
EVAL_AGENT_ID=... EVAL_API_KEY=... bash scripts/smoke_guards.sh
```

Expected: 1) `401`；2) `401`；3) `second` < `first` 且 < 1s；4) 10 个 `200` 后出现 `429`

- [ ] **Step 3: Commit**

```bash
git add scripts/smoke_guards.sh
git commit -m "test(guard): add smoke script for 401/429/cache acceptance"
```

---

### Task 16: 部署 + README + 许可声明

**Files:**
- Create: `docker-file/docker-compose.ashare.yml`
- Modify: `README.md`

**Interfaces:**
- Consumes: 所有前面的产出
- Produces: 公网可访问地址；README 含「二次开发」说明 + 评测表

- [ ] **Step 1: 写 `docker-file/docker-compose.ashare.yml`**（以 `docker-file/docker-compose.yml` 为底：只留 mysql / redis / backend / frontend；把示例库那两台服务去掉）

```yaml
services:
  mysql:
    image: mysql:8.0
    container_name: da-ashare-mysql
    environment:
      MYSQL_ROOT_PASSWORD: root
      MYSQL_DATABASE: saa_data_agent
    command: --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci
    volumes:
      - ./config/mysql/init:/docker-entrypoint-initdb.d
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "localhost", "-uroot", "-proot"]
      interval: 10s
      timeout: 5s
      retries: 10
    networks: [app-network]

  redis:
    image: redis:7-alpine
    container_name: da-ashare-redis
    networks: [app-network]

  backend:
    build:
      context: ..
      dockerfile: ./docker-file/Dockerfile-backend
    container_name: da-ashare-backend
    environment:
      - DATA_AGENT_DATASOURCE_URL=jdbc:mysql://mysql:3306/saa_data_agent?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&characterEncoding=utf8
      - DATA_AGENT_DATASOURCE_USERNAME=root
      - DATA_AGENT_DATASOURCE_PASSWORD=root
      - DATA_AGENT_DATASOURCE_SQL_INIT=always
      - REDIS_HOST=redis
      - REDIS_PORT=6379
      - GUARD_RATE_LIMIT_PER_MINUTE=10
      - AI_DASHSCOPE_API_KEY=${AI_DASHSCOPE_API_KEY}
    ports: ["8065:8065"]
    volumes:
      - /var/run/docker.sock:/var/run/docker.sock
    depends_on:
      mysql: {condition: service_healthy}
      redis: {condition: service_started}
    networks: [app-network]

  frontend:
    build:
      context: ..
      dockerfile: ./docker-file/Dockerfile-frontend
    container_name: da-ashare-frontend
    ports: ["3000:3000"]
    depends_on: [backend]
    networks: [app-network]

networks:
  app-network:
    driver: bridge
    name: "da-ashare-network"
```

（`docker-file/config/mysql/init/` 放三个 SQL：`01_schema.sql`←`sql/schema.sql`、`02_data.sql`←`sql/data.sql`、`03_stock_agent.sql`←`etl/schema.sql` + 数据由 `etl/load_stock.py` 在宿主机灌，或把 `stock_daily` 的 INSERT 导出成 `04_stock_data.sql` 一并放进 init 目录。）

- [ ] **Step 2: 云服务器上起服务**（4C8G；Docker 已装；仓库 clone 下来）

```bash
cd /opt/ashare-data-agent/docker-file
AI_DASHSCOPE_API_KEY=xxx docker compose -f docker-compose.ashare.yml up -d --build
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8065/v3/api-docs   # 期望 200
```

- [ ] **Step 3: 改 `README.md`**：在最上面加一段「二次开发说明」：

```markdown
> **本仓库基于 [spring-ai-alibaba/DataAgent](https://github.com/spring-ai-alibaba/DataAgent)（Apache-2.0）二次开发**，
> 原项目版权归其作者所有。本仓库的改动：
> 1. 业务库换成自建 A 股行情库 `stock_agent`（52 只 × 2015–2023，见 `etl/`）
> 2. 新增 3 份业务知识文档（`knowledge/`）与 40 题评测集（`eval/`），开/关业务知识召回的 EX 对照见 `eval/report.md`
> 3. 新增护栏：`SqlGuard` 只读 SQL 守卫、Redis 限流/问答缓存、Token 用量统计（`com.alibaba.cloud.ai.dataagent.guard`）
> 4. 演示地址：<填公网地址>；评测结果：<把 eval/report.md 的 EX 数字原样抄过来>
```

- [ ] **Step 4: Commit**

```bash
git add docker-file/docker-compose.ashare.yml README.md
git commit -m "docs: add deployment compose and secondary-development notes"
```

---

## 收尾（3/1–3/8）

- [ ] 用 `eval/run_eval.py --split test --tag holdout` 跑一次留出集（只跑一次），把结果补进 `eval/report.md`
- [ ] 录 2 分钟演示：问 U1–U4 四个问题 + 展示评测表
- [ ] 写简历条目（模板见 spec §7 / `简历描述.md` 风格）

---

## Self-Review 清单（写完计划自查）

1. **Spec 覆盖**：spec §1 用户故事 → Task 8/11 验证；§3 数据层 → Task 4/5/6；§4 知识库 → Task 7/8；§5 数据流改动点 → §6 与 Task 12/13；§6 护栏 → Task 12（SqlGuard）/13（Redis）/14（Token）/15（验证脚本）＋ 既有 API Key 在 Task 15 里验证；§7 评测 → Task 9/10/11；§8 部署 → Task 16；§9 排期 → 阶段一~五。
2. **无占位符**：所有新建文件都给了完整内容；唯一随执行产生的内容（`eval/report.md` 的数字、公网地址）在 Task 11/16 里有明确的生成方式。
3. **命名一致**：`SqlGuard.enforceReadOnly`、`AnswerCacheService.{key,get,put}`、`TokenUsageRecorder.{record,snapshot}`、`/api/metrics/token-usage`、环境变量 `EVAL_*` / `GUARD_*` / `REDIS_*` 全篇一致。
