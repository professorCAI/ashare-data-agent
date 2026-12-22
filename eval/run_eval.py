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
