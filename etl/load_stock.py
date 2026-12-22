# -*- coding: utf-8 -*-
"""把 D:\Quantitative Trading Framework\data 的两份 CSV 灌进 stock_agent 三张表（可重复执行）。

用法：
  python etl/load_stock.py \
    --pool "D:\Quantitative Trading Framework\data\股票池_日线_前复权.csv" \
    --index "D:\Quantitative Trading Framework\data\沪深300_日线.csv" \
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
