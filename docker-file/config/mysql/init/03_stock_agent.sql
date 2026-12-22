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
