<template>
  <section style="padding: 24px 32px">
    <h1 style="font-size: 22px; margin-bottom: 12px">点踩记录（badcase）</h1>
    <p v-if="!rows.length" style="color: #888">还没有点踩记录。</p>
    <v-table v-else density="compact">
      <thead>
        <tr><th>id</th><th>会话</th><th>消息</th><th>备注</th><th>时间</th></tr>
      </thead>
      <tbody>
        <tr v-for="r in rows" :key="r.id">
          <td>{{ r.id }}</td><td>{{ r.sessionId }}</td><td>{{ r.messageId }}</td>
          <td>{{ r.comment }}</td><td>{{ r.createTime }}</td>
        </tr>
      </tbody>
    </v-table>
  </section>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue';
const rows = ref<any[]>([]);
onMounted(async () => {
  rows.value = await fetch('/api/feedback/badcases').then(x => x.json());
});
</script>
