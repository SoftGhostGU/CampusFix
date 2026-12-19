<script setup>
import { ref, computed } from "vue";
import { api, message } from "./shared";
const lines = defineModel({ required: true }),
  items = ref([]),
  error = ref("");
async function load(event) {
  if (!event.target.open) return;
  try {
    items.value = (await api.get("/admin/stock")).data.items.filter(
      (m) => m.enabled,
    );
    error.value = "";
  } catch (e) {
    error.value = message(e);
  }
}
const item = (l) => items.value.find((m) => m.id === l.materialId);
const total = computed(() =>
  lines.value
    .reduce((n, l) => n + (item(l)?.price || 0) * l.quantity, 0)
    .toFixed(2),
);
</script>
<template>
  <details class="usage" @toggle="load">
    <summary>
      领用物资{{ lines.length ? " · 预计 ¥" + total : "（选填）" }}
    </summary>
    <p v-if="error" class="error">{{ error }}</p>
    <div class="usageLine" v-for="(l, i) in lines" :key="i">
      <select required v-model="l.materialId" :aria-label="'物资 ' + (i + 1)">
        <option disabled value="">请选择物资</option>
        <option
          v-for="m in items"
          :key="m.id"
          :value="m.id"
          :disabled="lines.some((x) => x !== l && x.materialId === m.id)"
        >
          {{ m.name }} · 余 {{ m.stock }}{{ m.unit }}
        </option>
      </select>
      <input
        type="number"
        required
        min="1"
        max="1000000"
        v-model.number="l.quantity"
        :aria-label="'数量 ' + (i + 1)"
      />
      <button type="button" @click="lines.splice(i, 1)">移除</button>
      <small v-if="item(l) && l.quantity > item(l).stock"
        >当前库存不足，请先入库或调整数量</small
      >
    </div>
    <button
      type="button"
      v-if="lines.length < items.length"
      @click="lines.push({ materialId: '', quantity: 1 })"
    >
      ＋ 添加物资
    </button>
  </details>
</template>
<style scoped>
.usage {
  font-size: 13px;
  margin-top: 10px;
  color: var(--pine);
}
summary {
  cursor: pointer;
}
.usageLine {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 62px auto;
  gap: 8px;
  align-items: center;
  margin: 8px 0;
}
.usageLine select,
.usageLine input {
  min-width: 0;
  width: 100%;
  border: 1px solid var(--input);
  border-radius: 6px;
  height: 34px;
  margin: 0;
  padding: 0 6px;
  color: var(--foreground);
  background: var(--card);
  font-size: 13px;
}
.usageLine small {
  color: var(--destructive);
  grid-column: 1/-1;
}
</style>
