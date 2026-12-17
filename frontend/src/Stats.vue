<script setup>
import { ref, reactive, computed, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { Skeleton } from "@/components/ui/skeleton";
import { onOrderChange } from "./live";
import { toast } from "./shared";
import { Download, ChevronRight } from "lucide-vue-next";
import OrderSummary from "./OrderSummary.vue";
import { useSession, api, day, message } from "./shared";
const route = useRoute();
const router = useRouter();
const param = (key, fallback) =>
  typeof route.query[key] === "string" ? route.query[key] : fallback;
const s = useSession(),
  data = ref(null),
  err = ref(""),
  filter = reactive({
    from: param("from", day(6)),
    to: param("to", day()),
    building: param("building", ""),
  });
let token = 0;
async function load(background = false) {
  const t = ++token;
  err.value = "";
  if (!background) data.value = null;
  const n = (Date.parse(filter.to) - Date.parse(filter.from)) / 86400000;
  if (!Number.isFinite(n) || n < 0 || n > 365) {
    err.value = "请选择有效日期范围，最长 366 天";
    return;
  }
  const params = { ...filter };
  if (!background) router.replace({ path: route.path, query: params });
  try {
    const res = await api.get("/stats/repairs", { params });
    if (token === t) data.value = res.data;
  } catch (e) {
    if (token === t) err.value = message(e);
  }
}
onOrderChange(() => load(true));
watch(filter, () => load(), { immediate: true });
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
const queue = (extra) => ({ path: s.home, query: { ...filter, ...extra } });

const pct = (n, total) => (total ? ((100 * n) / total).toFixed(1) + "%" : "—");
const service = computed(() => {
  const v = data.value.service;
  return {
    平均接单用时: v.averageMinutes == null ? "—" : v.averageMinutes + " 分钟",
    按时接单率: pct(v.onTime, v.responded),
    按时完工率: pct(v.finishedOnTime, data.value.completed),
  };
});
const matrix = computed(() => {
  const counts = new Map(
    data.value.heatmap.map((r) => [r.building + "|" + r.category, r.n]),
  );
  return (filter.building ? [filter.building] : s.options.buildings).map(
    (building) => ({
      building,
      values: s.options.categories.map(
        (c) => counts.get(building + "|" + c) || 0,
      ),
    }),
  );
});
const peak = computed(() => Math.max(1, ...data.value.heatmap.map((r) => r.n)));
const exporting = ref(false);
async function download() {
  exporting.value = true;
  try {
    const snapshot = {
      data: data.value,
      range: { ...filter },
      daily: daily.value,
      matrix: matrix.value,
      categories: s.options.categories,
      service: service.value,
    };
    const { exportStats } = await import("./exportStats");
    await exportStats(snapshot);
  } catch {
    toast("导出失败，请重试");
  } finally {
    exporting.value = false;
  }
}
</script>
<template>
  <main class="stats">
    <div class="summaryHead">
      <h1>维修统计</h1>
      <button
        class="export"
        :disabled="!data || exporting || !!err"
        @click="download"
      >
        <Download :size="16" />{{ exporting ? "正在导出…" : "导出 Excel" }}
      </button>
    </div>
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
    <p v-if="err" class="error" role="alert">
      {{ err }} <button type="button" @click="load()">重试</button>
    </p>
    <div
      v-else-if="!data"
      class="loading"
      role="status"
      aria-label="正在加载维修统计"
    >
      <Skeleton class="h-20 w-full" />
      <Skeleton class="h-48 w-full" />
    </div>
    <template v-else>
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
      <div class="service">
        <span v-for="(value, k) in service" :key="k"
          >{{ k }} <b>{{ value }}</b></span
        >
        <RouterLink :to="queue({ attention: 'risk' })"
          >即将超时 {{ data.service.soon }} · 已超时 {{ data.service.overdue }}
          <ChevronRight :size="14"
        /></RouterLink>
      </div>
      <div class="charts">
        <section>
          <h2>每日提交量</h2>
          <div class="bars">
            <div v-for="d in daily" :key="d.d" :title="d.d">
              <span>{{ d.n }}</span><i
                :style="{ height: 1 + (170 * d.n) / max + 'px' }"
              ></i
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
            :to="queue({ category: item.category })"
            >{{ item.category
            }}<span
              ><i
                :style="{ width: (100 * item.n) / data.total + '%' }"
              ></i></span
            >{{ item.n }} 单</RouterLink
          >
        </section>
      </div>
      <div class="breakdowns" v-if="data.byBuilding">
        <section>
          <h2>楼栋报修明细</h2>
          <table class="compact" aria-label="楼栋报修明细">
            <thead>
              <tr>
                <th scope="col">楼栋</th>
                <th scope="col">总计</th>
                <th scope="col">未完结</th>
                <th scope="col">已完成</th>
                <th scope="col">已取消</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in data.byBuilding" :key="row.building">
                <th scope="row">
                  <RouterLink :to="queue({ building: row.building })">
                    {{ row.building }}<ChevronRight :size="13" />
                  </RouterLink>
                </th>
                <td>{{ row.total }}</td>
                <td>{{ row.active }}</td>
                <td>{{ row.completed }}</td>
                <td>{{ row.canceled }}</td>
              </tr>
              <tr v-if="!data.byBuilding.length">
                <td colspan="5">当前范围内暂无报修</td>
              </tr>
            </tbody>
          </table>
        </section>
        <section>
          <h2>维修人员工作量</h2>
          <table class="compact" aria-label="维修人员工作量">
            <thead>
              <tr>
                <th scope="col">处理人</th>
                <th scope="col">待接单</th>
                <th scope="col">维修中</th>
                <th scope="col">已完成</th>
                <th scope="col">均分</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in data.byAssignee" :key="row.assignee_id">
                <th scope="row">{{ row.assignee }}</th>
                <td>{{ row.assigned }}</td>
                <td>{{ row.working }}</td>
                <td>{{ row.completed }}</td>
                <td>{{ row.rating ?? "—" }}</td>
              </tr>
              <tr v-if="!data.byAssignee.length">
                <td colspan="5">当前范围内暂无已派工单</td>
              </tr>
            </tbody>
          </table>
        </section>
        <section class="matrix">
          <div class="summaryHead">
            <h2>楼栋故障热力图</h2>
            <small>少 <i></i> 多</small>
          </div>
          <div class="heat">
            <table aria-label="楼栋故障热力图">
              <thead>
                <tr>
                  <th scope="col">楼栋</th>
                  <th v-for="c in s.options.categories" :key="c" scope="col">
                    {{ c }}
                  </th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="row in matrix" :key="row.building">
                  <th scope="row">{{ row.building }}</th>
                  <td v-for="(n, i) in row.values" :key="i">
                    <RouterLink
                      v-if="n"
                      :aria-label="
                        row.building +
                        ' ' +
                        s.options.categories[i] +
                        ' ' +
                        n +
                        ' 单'
                      "
                      :to="
                        queue({
                          building: row.building,
                          category: s.options.categories[i],
                        })
                      "
                      :style="{
                        '--intensity': Math.ceil((n / peak) * 82 + 12) + '%',
                      }"
                      :class="{ deep: n / peak > 0.54 }"
                      >{{ n }}</RouterLink
                    >
                    <span v-else>0</span>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
        <section class="waiting">
          <div class="summaryHead">
            <h2>等待派单</h2>
            <RouterLink :to="queue({ status: 'PENDING', sort: 'asc' })">
              查看全部<ChevronRight :size="14" />
            </RouterLink>
          </div>
          <OrderSummary
            waiting
            :orders="data.oldestPending"
            :query="{ ...filter, status: 'PENDING', sort: 'asc' }"
            label="等待最久的五张待派单工单"
            empty="当前范围内没有待派单工单"
          />
        </section>
      </div>
    </template>
  </main>
</template>
<style scoped>
.breakdowns {
  display: grid;
  grid-template-columns: 1.3fr 1fr;
  gap: 32px 6vw;
  margin-top: 32px;
}
.breakdowns section {
  min-width: 0;
}
.matrix,
.waiting {
  grid-column: 1 / -1;
}
@media (max-width: 960px) {
  .breakdowns {
    grid-template-columns: 1fr;
  }
}
</style>
<style scoped>
.export {
  font-size: 13px;
  color: var(--pine);
  padding: 7px 12px;
  border: 1px solid var(--rule);
  border-radius: 7px;
}
.export:hover {
  background: var(--accent);
}
.service {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px 28px;
  padding: 16px 0;
  border-bottom: 1px solid var(--rule);
  color: var(--muted-foreground);
  font-size: 13px;
}
.service b {
  margin-left: 5px;
  font-weight: 600;
  color: var(--foreground);
}
.service a {
  color: var(--pine);
  margin-left: auto;
}
.heat {
  overflow: auto;
}
.heat table {
  width: 100%;
  table-layout: fixed;
  min-width: 400px;
  font-size: 13px;
  border-spacing: 3px;
  border-collapse: separate;
  text-align: center;
}
.heat th {
  font-weight: 500;
  white-space: nowrap;
  padding: 6px 0;
  color: var(--muted-foreground);
}
.heat th:first-child {
  width: 88px;
  text-align: left;
}
.heat td > * {
  display: block;
  line-height: 32px;
  border-radius: 4px;
  background: var(--sidebar);
  font-variant-numeric: tabular-nums;
  color: var(--muted-foreground);
}
.heat td a {
  background: color-mix(in srgb, #28634e var(--intensity), #f0f7f2);
  color: #122b21;
  font-weight: 550;
}
.heat td a.deep {
  color: #fff;
}
.heat td a:hover {
  box-shadow: inset 0 0 0 2px var(--foreground);
}
.summaryHead small {
  display: flex;
  align-items: center;
  gap: 6px;
}
.summaryHead i {
  width: 60px;
  height: 9px;
  background: linear-gradient(90deg, #e8f1ea, #28634e);
}
@media (max-width: 650px) {
  .service a {
    margin-left: 0;
  }
}
</style>
