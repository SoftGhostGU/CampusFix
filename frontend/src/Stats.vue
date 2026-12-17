<script setup>
import { ref, reactive, computed, watch } from "vue";
import { useSession, api, day, message } from "./shared";
const s = useSession(),
  data = ref(null),
  err = ref(""),
  filter = reactive({ from: day(6), to: day(), building: "" });
let token = 0;
watch(
  filter,
  async () => {
    const t = ++token;
    err.value = "";
    data.value = null;
    const n = (Date.parse(filter.to) - Date.parse(filter.from)) / 86400000;
    if (!Number.isFinite(n) || n < 0 || n > 365) {
      err.value = "请选择有效日期范围，最长 366 天";
      return;
    }
    try {
      const res = await api.get("/stats/repairs", { params: filter });
      if (token === t) data.value = res.data;
    } catch (e) {
      if (token === t) err.value = message(e);
    }
  },
  { immediate: true },
);
const daily = computed(() => {
  const counts = Object.fromEntries(
    data.value.daily.map((d) => [d.dayKey, d.n]),
  );
  const start = Date.parse(filter.from);
  return Array.from(
    { length: 1 + (Date.parse(filter.to) - start) / 86400000 },
    (_, i) => {
      const d = new Date(start + i * 86400000).toISOString().slice(0, 10);
      return { d, n: counts[d] || 0 };
    },
  );
});
const max = computed(() => Math.max(1, ...daily.value.map((d) => d.n)));
</script>
<template>
  <main class="stats">
    <h1>维修统计</h1>
    <div class="scope">
      <select aria-label="楼栋" v-model="filter.building">
        <option value="">全部楼栋</option>
        <option v-for="b in s.options.buildings" :key="b">
          {{ b }}
        </option></select
      ><input aria-label="开始日期" type="date" v-model="filter.from" />至<input
        aria-label="结束日期"
        type="date"
        v-model="filter.to"
      />
    </div>
    <p v-if="err" class="error">{{ err }}</p>
    <template v-if="data">
      <div class="metrics">
        <div
          v-for="(v, label) in {
            提交工单: data.total,
            已完成: data.completed,
            完成率: data.total
              ? ((100 * data.completed) / data.total).toFixed(1) + '%'
              : '—',
            平均评分: data.averageRating ?? '—',
          }"
          :key="label"
        >
          {{ label }}<strong>{{ v }}</strong
          ><small v-if="label === '平均评分'"
            >{{ data.reviewCount }} 条评价</small
          >
        </div>
      </div>
      <div class="charts">
        <section>
          <h2>每日提交量</h2>
          <div class="bars">
            <div v-for="d in daily" :key="d.d" :title="d.d">
              <span>{{ d.n }}</span
              ><i :style="{ height: 1 + (170 * d.n) / max + 'px' }"></i
              >{{ d.d.slice(5) }}
            </div>
          </div>
        </section>
        <section>
          <h2>故障类型分布</h2>
          <p v-if="!data.total">所选时间内没有工单</p>
          <RouterLink
            v-for="item in data.byCategory"
            :key="item.category"
            :to="{
              path: s.home,
              query: { ...filter, category: item.category },
            }"
            >{{ item.category
            }}<span
              ><i
                :style="{ width: (100 * item.n) / data.total + '%' }"
              ></i></span
            >{{ item.n }} 单</RouterLink
          >
        </section>
      </div>
    </template>
  </main>
</template>
