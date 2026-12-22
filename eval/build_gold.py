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
