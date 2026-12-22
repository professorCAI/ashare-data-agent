<template>
  <section style="padding: 24px 32px; max-width: 920px">
    <h1 style="font-size: 22px; margin-bottom: 12px">自选股</h1>
    <v-text-field v-model="q" label="搜索代码 / 名称 / 行业" density="compact" hide-details
      style="max-width: 360px; margin-bottom: 12px" @update:model-value="onSearch" />
    <v-list v-if="results.length" density="compact" style="max-width: 460px; margin-bottom: 16px">
      <v-list-item v-for="r in results" :key="r.code" :title="`${r.code} ${r.name}`" :subtitle="r.industry">
        <template #append>
          <v-btn size="small" @click="add(r.code)">加入自选</v-btn>
        </template>
      </v-list-item>
    </v-list>
    <v-table density="compact">
      <thead>
        <tr><th>代码</th><th>名称</th><th>行业</th><th>备注</th><th></th></tr>
      </thead>
      <tbody>
        <tr v-for="w in list" :key="w.code">
          <td>{{ w.code }}</td><td>{{ w.name }}</td><td>{{ w.industry }}</td><td>{{ w.note }}</td>
          <td><v-btn size="small" variant="text" color="red" @click="remove(w.code)">移除</v-btn></td>
        </tr>
      </tbody>
    </v-table>
    <p v-if="!list.length" style="color: #888; margin-top: 8px">还没有自选股，先搜一只加入吧。</p>
  </section>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue';

interface StockHit { code: string; name: string; industry: string }
interface WatchItem extends StockHit { note: string }

const q = ref('');
const results = ref<StockHit[]>([]);
const list = ref<WatchItem[]>([]);
let timer: ReturnType<typeof setTimeout> | null = null;

async function loadList() {
  const r = await fetch('/api/watchlist').then(x => x.json());
  list.value = Array.isArray(r) ? r : [];
}

function onSearch(v: string) {
  if (timer) clearTimeout(timer);
  timer = setTimeout(async () => {
    if (!v || !v.trim()) { results.value = []; return; }
    results.value = await fetch(`/api/stocks/search?q=${encodeURIComponent(v.trim())}`).then(x => x.json());
  }, 250);
}

async function add(code: string) {
  const res = await fetch('/api/watchlist', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code, note: '' }),
  });
  if (!res.ok) { const j = await res.json().catch(() => ({})); alert(j.message || '加入失败'); return; }
  results.value = []; q.value = '';
  await loadList();
}

async function remove(code: string) {
  await fetch(`/api/watchlist/${code}`, { method: 'DELETE' });
  await loadList();
}

onMounted(loadList);
</script>
