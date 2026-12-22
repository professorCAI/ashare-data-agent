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
