<template>
  <section class="ov">
    <div class="ov-head">
      <h1>市场概览</h1>
      <span class="ov-date">{{ data?.tradeDate || '--' }} · 股票池 52 只</span>
    </div>
    <div class="ov-cards">
      <div class="ov-card"><div class="n up">{{ data?.up ?? '-' }}</div><div class="k">上涨</div></div>
      <div class="ov-card"><div class="n down">{{ data?.down ?? '-' }}</div><div class="k">下跌</div></div>
      <div class="ov-card"><div class="n">{{ data?.flat ?? '-' }}</div><div class="k">平盘</div></div>
      <div class="ov-card"><div class="n">{{ data?.total ?? '-' }}</div><div class="k">有行情</div></div>
    </div>
    <div class="ov-cols">
      <div>
        <h2>涨幅前 5</h2>
        <table>
          <tr v-for="r in data?.topGainers || []" :key="r.code">
            <td>{{ r.code }} {{ r.name }}</td><td class="up">{{ r.pct }}%</td>
          </tr>
        </table>
      </div>
      <div>
        <h2>成交额前 5</h2>
        <table>
          <tr v-for="r in data?.topAmount || []" :key="r.code">
            <td>{{ r.code }} {{ r.name }}</td><td>{{ (Number(r.amount) / 1e8).toFixed(2) }} 亿</td>
          </tr>
        </table>
      </div>
    </div>
    <h2>行业涨跌幅（等权平均）</h2>
    <table>
      <tr v-for="i in data?.industries || []" :key="i.industry">
        <td>{{ i.industry }}</td><td :class="Number(i.avgPct) >= 0 ? 'up' : 'down'">{{ i.avgPct }}%</td>
      </tr>
    </table>
  </section>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue';
const data = ref<any>(null);
onMounted(async () => { data.value = await fetch('/api/market/overview').then((r) => r.json()); });
</script>

<style scoped>
.ov { padding: 24px 32px; }
.ov-head { display: flex; align-items: baseline; gap: 12px; margin-bottom: 16px; }
.ov-head h1 { font-size: 22px; }
.ov-date { color: #888; font-size: 13px; }
.ov-cards { display: flex; gap: 16px; margin-bottom: 20px; }
.ov-card { border: 1px solid #e5e7eb; border-radius: 8px; padding: 12px 20px; min-width: 110px; }
.ov-card .n { font-size: 26px; font-weight: 600; }
.ov-card .k { font-size: 12px; color: #888; }
.up { color: #16a34a; }
.down { color: #dc2626; }
.ov-cols { display: flex; gap: 40px; margin-bottom: 24px; }
h2 { font-size: 16px; margin: 0 0 8px; }
table { border-collapse: collapse; font-size: 14px; }
td { padding: 4px 16px 4px 0; }
</style>
