# -*- coding: utf-8 -*-
"""把 result_A.csv / result_B.csv 汇成 eval/report.md。"""
import csv
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
QS = {json.loads(l)["id"]: json.loads(l)
      for l in (HERE / "questions.jsonl").read_text(encoding="utf-8").splitlines() if l.strip()}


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
            lines.append(f"| {qid} | {'✓' if a[qid]['ok'] == '1' else '✗'} | {'✓' if b[qid]['ok'] == '1' else '✗'} |")
    (HERE / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("wrote", HERE / "report.md")


if __name__ == "__main__":
    main()
