#!/usr/bin/env bash
# 护栏验收：401 / 缓存 / 429。用法：
#   EVAL_AGENT_ID=1 EVAL_API_KEY=xxx bash scripts/smoke_guards.sh
# 注意：第 3、4 段会真跑问题（会消耗 token）；第 4 段需要后端以默认限流（10/分）启动。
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

echo "== 4) 限流：连打 12 次（默认 10/分）-> 期望出现 429"
for i in $(seq 1 12); do
  curl -s -o /dev/null -w "%{http_code} " -G -H "X-API-Key: $KEY" "$BASE/api/stream/search" \
    --data-urlencode "agentId=$AGENT_ID" --data-urlencode "query=x$i"
done
echo
