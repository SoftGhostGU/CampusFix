<script setup>
import { campuses, matchesBuilding } from "./campus";
import LocationOptions from "./LocationOptions.vue";
import { inject, ref, reactive, computed, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { Skeleton } from "@/components/ui/skeleton";
import { onOrderChange } from "./live";
import { toast } from "./shared";
import { Download, ChevronRight, MessagesSquare } from "lucide-vue-next";
import OrderSummary from "./OrderSummary.vue";
import { useSession, api, day, message } from "./shared";
import TrendChart from "./TrendChart.vue";
import { deadline } from "./deadline";
const openAssistant = inject("openAssistant");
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
  const previous = Object.fromEntries(
    (data.value.previousDaily || []).map((d) => [d.dayKey, d.n]),
  );
  const priorStart = start - (Date.parse(filter.to) - start) - 86400000;
  return Array.from(
    { length: 1 + (Date.parse(filter.to) - start) / 86400000 },
    (_, i) => {
      const d = new Date(start + i * 86400000).toISOString().slice(0, 10);
      const previousDate = new Date(priorStart + i * 86400000)
        .toISOString()
        .slice(0, 10);
      return {
        d,
        n: counts[d] || 0,
        previousDate,
        prior: previous[previousDate] || 0,
      };
    },
  );
});
const priorTotal = computed(() =>
  daily.value.reduce((sum, d) => sum + d.prior, 0),
);
const difference = computed(() => data.value.total - priorTotal.value);
const active = computed(() =>
  data.value.byBuilding.reduce((sum, r) => sum + r.active, 0),
);
const palette = [
  "#116450",
  "#57a787",
  "#9dccaf",
  "#7e9ab4",
  "#c1cddb",
  "#8a78ac",
  "#ca984e",
  "#ba6570",
];
const categoryColor = (i) => palette[i % palette.length];
const donut = computed(() => {
  let start = 0;
  return (
    "conic-gradient(" +
    data.value.byCategory
      .map((c, i) => {
        const end = start + (c.n * 100) / data.value.total;
        const slice =
          categoryColor(i) +
          " " +
          start +
          "% " +
          (end - Math.min(0.4, (end - start) / 6)) +
          "%, var(--card) 0 " +
          end +
          "%";
        start = end;
        return slice;
      })
      .join(",") +
    ")"
  );
});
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
  return (
    filter.building && !campuses.includes(filter.building)
      ? [filter.building]
      : [
          ...data.value.byBuilding.map((r) => r.building),
          ...s.options.buildings.filter(
            (b) =>
              matchesBuilding(b, filter.building) &&
              !data.value.byBuilding.some((r) => r.building === b),
          ),
        ]
  ).map((building) => ({
    building,
    values: s.options.categories.map(
      (c) => counts.get(building + "|" + c) || 0,
    ),
  }));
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
    <div class="statsHead">
      <h1>维修统计</h1>
      <div class="scope">
        <select aria-label="楼栋" v-model="filter.building">
          <LocationOptions filter :buildings="s.options.buildings" /></select
        ><input
          aria-label="开始日期"
          type="date"
          v-model="filter.from"
        />至<input aria-label="结束日期" type="date" v-model="filter.to" />
      </div>
      <button
        class="export"
        :disabled="!data || exporting || !!err"
        @click="download"
      >
        <Download :size="16" />{{ exporting ? "正在导出…" : "导出 Excel" }}
      </button>
      <button
        class="weeklyLink"
        title="全部楼栋近 7 天的维修周报"
        @click="openAssistant('weekly')"
      >
        <MessagesSquare />{{
          filter.building || filter.from !== day(6) || filter.to !== day()
            ? "全校近 7 天周报"
            : "查看周报"
        }}
      </button>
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
        <div>
          提交工单<strong>{{ data.total }}</strong
          ><small
            >较前 {{ daily.length }} 天{{
              difference === 0
                ? "持平"
                : (difference > 0 ? "增加 " : "减少 ") +
                  Math.abs(difference) +
                  " 单"
            }}</small
          >
        </div>
        <div>
          已完成<strong>{{ data.completed }}</strong
          ><small
            >完成率 {{ pct(data.completed, data.total) }} ·
            {{ data.completed }} / {{ data.total }} 单</small
          >
        </div>
        <div>
          未完结<strong>{{ active }}</strong
          ><small>按时完工率 {{ service.按时完工率 }}</small>
        </div>
        <div>
          平均接单用时<strong>{{ service.平均接单用时 }}</strong
          ><small>按时接单率 {{ service.按时接单率 }}</small>
        </div>
        <div>
          领用材料费<strong
            >¥ {{ Number(data.materialCost ?? 0).toFixed(2) }}</strong
          ><small>按领用时单价计算</small>
        </div>
        <div>
          平均评分<strong
            >{{ data.reviewCount ? Number(data.averageRating).toFixed(1) : "—"
            }}<span v-if="data.reviewCount" class="ratingBase">
              / 5</span
            ></strong
          >
          <small>{{ data.reviewCount }} 条评价</small>
        </div>
      </div>
      <div class="charts">
        <section class="trend">
          <div class="summaryHead">
            <h2>每日提交量</h2>
            <div class="legend">
              <i />本期 {{ data.total }}<i />前 {{ daily.length }} 天
              {{ priorTotal }}
            </div>
          </div>
          <TrendChart :daily="daily" />
        </section>
        <section class="distribution">
          <h2>
            故障类型分布<small v-if="data.total" class="categoryHint"
              >点击类型查看工单</small
            >
          </h2>
          <p v-if="!data.total">所选时间内没有工单</p>
          <div v-else class="donutChart">
            <div class="donut" :style="{ background: donut }">
              <div>
                <b>{{ data.total }}</b>提交工单
              </div>
            </div>
            <div class="catRows">
              <RouterLink
                v-for="(item, i) in data.byCategory"
                :key="item.category"
                :to="queue({ category: item.category })"
                :aria-label="item.category + '，查看工单 ' + item.n + ' 单'"
              >
                <i :style="{ background: categoryColor(i) }" />{{ item.category
                }}<b>{{ item.n }}</b
                ><small>{{ pct(item.n, data.total) }}</small
                ><ChevronRight :size="14" />
              </RouterLink>
            </div>
          </div>
        </section>
      </div>
      <div class="breakdowns" v-if="data.byBuilding">
        <section class="buildings">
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
        <section class="workload">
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
          <div class="riskSummary">
            <div class="summaryHead">
              <h2>时限预警</h2>
              <RouterLink :to="queue({ attention: 'risk' })"
                >即将超时 {{ data.service.soon }} · 已超时
                {{ data.service.overdue }} <ChevronRight
              /></RouterLink>
            </div>
            <RouterLink
              v-for="r in data.risks"
              :key="r.id"
              :to="{
                path: s.home + '/' + r.id,
                query: { ...filter, attention: 'risk' },
              }"
            >
              <span>{{ r.description }}</span><b :class="r.attention">{{
                deadline(r)
              }}</b>
            </RouterLink>
          </div>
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
                  <th scope="col">合计</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="row in matrix" :key="row.building">
                  <th scope="row" :title="row.building">{{ row.building }}</th>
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
                  <th>{{ row.values.reduce((sum, v) => sum + v, 0) }}</th>
                </tr>
              </tbody>
              <tfoot>
                <tr>
                  <th>合计</th>
                  <th v-for="cat in s.options.categories" :key="cat">
                    {{
                      data.byCategory.find((r) => r.category === cat)?.n || 0
                    }}
                  </th>
                  <th>{{ data.total }}</th>
                </tr>
              </tfoot>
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
.stats {
  padding: 0 32px 32px;
  min-width: 0;
}
.statsHead,
.statsHead button,
.statsHead .scope,
.legend,
.donutChart,
.riskSummary > a {
  display: flex;
  align-items: center;
  gap: 9px;
}
.statsHead {
  flex-wrap: wrap;
  min-height: 82px;
  padding: 14px 0;
}
.statsHead h1 {
  margin-right: auto;
}
.statsHead .scope {
  margin: 0;
}
.statsHead button,
.statsHead .scope > * {
  width: auto;
  margin: 0;
  min-height: 34px;
  font-size: 13px;
  background: var(--card);
  border: 1px solid var(--rule);
  border-radius: 7px;
  padding: 5px 10px;
}
.statsHead button:hover {
  border-color: var(--pine);
}
.statsHead .weeklyLink {
  background: var(--pine);
  color: var(--primary-foreground);
}
.stats .metrics {
  grid-template-columns: repeat(6, minmax(0, 1fr));
  margin: 0;
  border: none;
  padding: 6px 0 26px;
  gap: 0;
}
.metrics > div {
  padding-left: clamp(14px, 1.6vw, 26px);
  border-left: 1px solid var(--rule);
  font-size: 13px;
}
.metrics > div:first-child {
  padding-left: 0;
  border: none;
}
.metrics strong {
  color: var(--foreground);
  font: 650 clamp(21px, 1.85vw, 29px)/1.3 var(--num);
  overflow-wrap: anywhere;
  letter-spacing: -0.6px;
  margin: 6px 0;
}
.metrics small,
.legend,
.catRows small {
  font-size: 12px;
  color: var(--muted-foreground);
}
.stats .charts,
.breakdowns {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(0, 1fr);
  gap: 18px;
  align-items: stretch;
  margin: 0;
}
.breakdowns {
  margin-top: 18px;
}
.stats section {
  border: 1px solid var(--rule);
  border-radius: 11px;
  padding: 19px 22px;
  min-width: 0;
  overflow: auto;
}
.stats h2 {
  font-size: 14px;
  margin: 0;
  font-weight: 600;
}
.charts section {
  min-height: 278px;
}
.legend i,
.catRows i {
  height: 8px;
  width: 8px;
  background: var(--pine);
  border-radius: 50%;
  flex: none;
}
.legend i + i {
  background: #97aec0;
  margin-left: 6px;
}
.donutChart {
  gap: 7%;
  min-height: 211px;
  padding-top: 12px;
}
.donut {
  border-radius: 50%;
  aspect-ratio: 1;
  width: 41%;
  max-width: 178px;
  display: grid;
  place-items: center;
  flex: none;
}
.donut div {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: var(--background);
  color: var(--muted-foreground);
  width: 70%;
  aspect-ratio: 1;
  border-radius: 50%;
  font-size: 12px;
}
.donut b {
  font: 650 26px var(--num);
  color: var(--foreground);
}
.catRows {
  flex: 1;
  min-width: 0;
}
.charts .catRows a {
  min-height: 35px;
  gap: 9px;
  justify-content: start;
  overflow-wrap: anywhere;
}
.catRows b {
  margin-left: auto;
}
.catRows small {
  min-width: 49px;
  text-align: right;
}
.matrix {
  order: -2;
}
.workload {
  order: -1;
}
.matrix .heat {
  margin-top: 13px;
  max-height: 282px;
}
.matrix .heat table {
  width: 100%;
  min-width: 526px;
}
.riskSummary {
  margin-top: 22px;
}
.riskSummary > a {
  margin-top: 12px;
  justify-content: space-between;
  color: var(--muted-foreground);
}
.riskSummary > a span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.riskSummary b {
  flex: none;
  color: #a86613;
}
.riskSummary b.overdue {
  color: var(--destructive);
}
.workload .compact :is(th, td) {
  padding: 10px 6px;
}
.stats .compact {
  margin-top: 12px;
}
@container page (max-width:1150px) {
  .stats .metrics {
    grid-template-columns: repeat(3, 1fr);
    row-gap: 20px;
  }
  .metrics > div:nth-child(4) {
    padding: 0;
    border: none;
  }
  .stats {
    padding-inline: 22px;
  }
}
@container page (max-width:990px) {
  .stats .charts,
  .breakdowns {
    grid-template-columns: minmax(0, 1fr);
  }
  .stats .charts {
    display: contents;
  }
  .stats {
    display: flex;
    flex-direction: column;
    gap: 16px;
  }
  .stats .breakdowns {
    display: contents;
  }
  .stats .metrics {
    padding-bottom: 6px;
  }
  .matrix,
  .workload {
    order: 0;
  }
  .statsHead .scope {
    order: 2;
    width: 100%;
  }
}
@container page (max-width:640px) {
  .stats {
    padding: 0 16px 28px;
  }
  .statsHead {
    gap: 7px;
    padding-bottom: 0;
  }
  .statsHead h1 {
    font-size: 20px;
  }
  .statsHead .scope {
    gap: 6px;
  }
  .statsHead .scope select {
    width: 100%;
  }
  .statsHead .scope input {
    flex: 1;
    min-width: 0;
    width: 38%;
    padding-inline: 6px;
  }
  .statsHead button {
    font-size: 12px;
    height: 37px;
    padding-inline: 7px;
  }
  .stats .metrics {
    grid-template-columns: 1fr 1fr;
    row-gap: 17px;
  }
  .metrics > div:nth-child(odd) {
    border: none;
    padding: 0;
  }
  .metrics > div:nth-child(even) {
    padding-left: 16px;
    border-left: 1px solid var(--rule);
  }
  .stats section {
    padding: 16px 13px;
  }
  .charts section {
    min-height: 0;
  }
  .donutChart {
    min-height: 0;
    gap: 4%;
  }
  .donut {
    width: 36%;
  }
  .stats .compact {
    min-width: 335px;
  }
  .legend {
    gap: 5px;
  }
  .stats .summaryHead a {
    font-size: 12px;
  }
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
  overflow: hidden;
  text-overflow: ellipsis;
  font-weight: 500;
  white-space: nowrap;
  padding: 6px 0;
  color: var(--muted-foreground);
}
.heat th:first-child {
  width: 136px;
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
.matrix .summaryHead i {
  width: 60px;
  height: 9px;
  background: linear-gradient(90deg, #e8f1ea, #28634e);
}
@container page (min-width:641px) and (max-width:990px) {
  .matrix {
    order: 1;
  }
  .distribution,
  .buildings,
  .workload,
  .waiting {
    order: 2;
  }
  .statsHead .scope {
    order: 0;
    width: auto;
  }
  .statsHead .scope > * {
    min-width: 0;
    padding: 5px;
    font-size: 12px;
  }
  .statsHead h1 {
    font-size: 21px;
  }
  .stats .metrics {
    grid-template-columns: repeat(4, 1fr);
  }
  .metrics > div:nth-child(4) {
    border-left: 1px solid var(--rule);
    padding-left: 16px;
  }
  .metrics > div:nth-child(n + 5) {
    grid-column: span 2;
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    border: none;
    padding: 0;
  }
  .metrics > div:nth-child(n + 5) strong {
    font-size: 14px;
    margin: 0;
  }
  .stats .metrics {
    row-gap: 10px;
  }
  .statsHead .weeklyLink {
    font-size: 12px;
    padding: 6px;
  }
}
@container page (max-width:990px) {
  .stats .statsHead {
    min-height: 65px;
  }
}
.ratingBase {
  font-size: 15px;
  color: var(--muted-foreground);
  font-weight: 500;
}
.categoryHint {
  margin-left: 12px;
  font-size: 12px;
  font-weight: 400;
  color: var(--muted-foreground);
}
.charts .catRows a:is(:hover, :focus-visible) {
  background: var(--accent);
  color: var(--pine);
}
</style>
