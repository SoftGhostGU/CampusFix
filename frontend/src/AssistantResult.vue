<script setup>
import { computed } from "vue";
import { useRouter } from "vue-router";
import { ArrowUpRight, FileDown, ClipboardPenLine } from "lucide-vue-next";
import { stamp } from "./shared";
import Status from "./Status.vue";
const props = defineProps({
  insight: String,
  answer: { type: Object, required: true },
});
const emit = defineEmits(["close", "fill", "query"]);
const router = useRouter();
const report = computed(() => props.answer.report);
const title = computed(
  () =>
    ({ week: "维修周报", today: "今日报修汇总", month: "近 30 天报修汇总" })[
      props.answer.scope?.period
    ],
);
const money = (n) => Number(n).toFixed(2);
const parts = computed(
  () =>
    props.answer.stock || props.answer.parts?.rows || report.value?.materials,
);
const devices = computed(() => props.answer.devices);
const highest = computed(() =>
  Math.max(1, ...report.value.buildings.map((b) => b.n)),
);
const measures = computed(() => {
  const t = report.value.totals;
  return [
    ["提交", t.total],
    ["已完成", t.finished],
    ["未结", t.active],
    ["待派单", t.pending],
    ["当前超时", t.overdue],
    ["返修单", t.reworks],
  ];
});
const finding = computed(() => {
  const r = report.value,
    t = r.totals;
  if (!t.total) return "所选范围内没有工单。";
  const leaders = r.buildings
    .filter((b) => b.n === r.buildings[0].n)
    .map((b) => b.label);
  return (
    leaders.join("、") +
    (leaders.length > 1 ? " 等楼栋并列最多，各" : " 提交最多，共") +
    r.buildings[0].n +
    " 单。" +
    (t.overdue
      ? "优先跟进 " + t.overdue + " 张超时工单。"
      : t.pending
        ? "有 " + t.pending + " 张工单待派，请核对人员负载。"
        : "当前没有超时或待派工单。")
  );
});
async function go(path) {
  const failure = await router.push(path);
  if (!failure || failure.type === 16) emit("close");
}
function download() {
  const r = report.value;
  const text = [
    "# 华东师范大学 · " + title.value,
    r.start + " 至 " + r.end + "，按提交日期统计，截至导出前最近一次查询。",
    "报修范围 " + r.building + "，类型 " + r.category,
    measures.value.map(([k, v]) => k + " " + v + " 单").join("，") +
      "。累计材料费 " +
      money(r.totals.cost) +
      " 元。",
    finding.value,
    ...(props.insight ? ["## AI 解读（供核对）", props.insight] : []),
    "## 楼栋提交量（前 8）",
    ...r.buildings.map((b) => "- " + b.label + " " + b.n + " 单"),
    "## 故障类型（前 8）",
    ...r.types.map((b) => "- " + b.label + " " + b.n + " 单"),
    "## 领用物资（前 10）",
    ...r.materials.map(
      (m) =>
        "- " +
        m.name +
        " 领用 " +
        m.used +
        m.unit +
        "，库存 " +
        m.stock +
        m.unit +
        "，预警线 " +
        m.threshold +
        m.unit,
    ),
    "数据来自 CampusFix。完工、未结、返修和超时均以所选提交范围内的工单为准，未结不含已撤回，费用仅计领用材料。",
  ].join("\n\n");
  const url = URL.createObjectURL(
    new Blob([text], { type: "text/markdown;charset=utf-8" }),
  );
  const a = document.createElement("a");
  a.href = url;
  a.download = title.value + "-" + r.end + ".md";
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
</script>
<template>
  <p v-if="answer.note" class="note">{{ answer.note }}</p>
  <template v-if="answer.personal">
    <button
      v-for="o in answer.personal"
      :key="o.id"
      class="record personalRecord"
      @click="go('/my/orders/' + o.id)"
    >
      <div class="across">
        <Status
          :state="o.status"
          :pending-review="o.status === 'COMPLETED' && !o.rating"
        /><small>{{ o.orderNo }} <ArrowUpRight /></small>
      </div>
      <strong>{{ o.description }}</strong>
      <small
        >{{ o.building }} · {{ o.room }}　{{ stamp(o.created_time) }}</small
      >
      <span v-if="o.lastNote || o.result_desc">{{
        o.result_desc || o.lastNote
      }}</span><span class="visitOrder"
        >{{ o.status === "COMPLETED" && !o.rating ? "去评价" : "查看详情"
        }}<ArrowUpRight
      /></span>
    </button>
    <button v-if="answer.more" class="assistLink" @click="go('/my/orders')">
      查看全部报修 <ArrowUpRight />
    </button>
  </template>
  <div v-if="answer.draft" class="draft">
    <h3>报修草稿</h3>
    <p>
      {{ answer.draft.building || "待填楼栋" }} /
      {{ answer.draft.room || "待填房间" }}　{{
        answer.draft.category || "待选类型"
      }}
    </p>
    <p>
      {{ answer.draft.description || "例如，洗手池接口漏水，放水时持续滴水。" }}
    </p>
    <button
      v-if="answer.draft.description"
      class="assistLink"
      @click="emit('fill', answer.draft)"
    >
      <ClipboardPenLine />带入报修表单
    </button>
  </div>
  <template v-if="devices">
    <button
      class="record"
      v-for="a in devices"
      :key="a.id"
      @click="go({ path: '/admin/assets', query: { code: a.code } })"
    >
      <div class="across">
        <strong>{{ a.name }} · {{ a.code }}</strong
        ><ArrowUpRight />
      </div>
      <small
        >{{ a.building }} / {{ a.room }}　{{ a.category }} ·
        {{
          { ACTIVE: "启用", PAUSED: "已停用", RETIRED: "已报废" }[a.state]
        }}</small
      >
      <span
        >完工 {{ a.finished }} 次　未结 {{ a.openCount }} 单　材料费 ¥{{
          money(a.cost)
        }}</span
      >
    </button>
    <small v-if="answer.moreDevices"
      >仅显示前 10 台，请输入完整设备编号。</small
    >
    <h3 v-if="answer.history?.length">最近维修记录</h3>
    <button
      v-for="o in answer.history"
      :key="o.id"
      class="record"
      @click="go('/admin/orders/' + o.id)"
    >
      <div class="across">
        <small>{{ stamp(o.created_time) }} · #{{ o.id }}</small
        ><Status :state="o.status" />
      </div>
      <strong>{{ o.description }}</strong><small v-if="o.result_desc">{{
        o.result_desc
      }}</small>
    </button>
  </template>
  <template v-if="report">
    <div class="across">
      <h3>{{ title }}</h3>
      <button class="assistLink" @click="download"><FileDown />下载报告</button>
    </div>
    <small
      >{{ report.start }} 至 {{ report.end }} ·
      {{ report.building === "全部" ? "全校" : report.building }} ·
      按提交时间</small
    >
    <div class="facts">
      <div v-for="[k, v] in measures" :key="k">
        <small>{{ k }}</small><strong>{{ v }}</strong>
      </div>
    </div>
    <p>累计领用材料费 ¥{{ money(report.totals.cost) }}。{{ finding }}</p>
    <template v-if="report.totals.total">
      <h3>楼栋报修量 <small>前 8 名</small></h3>
      <div v-for="b in report.buildings" :key="b.label" class="bar">
        <span>{{ b.label }}</span>
        <div><i :style="{ width: (b.n / highest) * 100 + '%' }" /></div>
        <b>{{ b.n }}</b>
      </div>
      <h3>故障类型 <small>前 8 类</small></h3>
      <div class="categories">
        <span v-for="c in report.types" :key="c.label"
          >{{ c.label }} {{ c.n }}</span
        >
      </div>
    </template>
  </template>
  <template v-if="parts">
    <h3>
      {{
        answer.stock
          ? answer.scope.tool === "LOW"
            ? "低库存预警"
            : "物资库存"
          : answer.parts?.basis || "同期工单领用"
      }}
      <small v-if="answer.stock">{{ answer.keyword }}</small>
    </h3>
    <table v-if="parts.length" aria-label="物资核对">
      <thead>
        <tr>
          <th>物资</th>
          <th v-if="!answer.stock">领用</th>
          <th>现存</th>
          <th>预警线</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="m in parts" :key="m.id">
          <td>
            <button
              class="assistLink"
              @click="go({ path: '/admin/stock', query: { q: m.name } })"
            >
              {{ m.name }}<ArrowUpRight />
            </button>
          </td>
          <td v-if="!answer.stock">{{ m.used }}{{ m.unit }}</td>
          <td :class="{ warn: !m.enabled || m.stock <= m.threshold }">
            {{ m.enabled ? m.stock + m.unit : "停用"
            }}<small v-if="m.enabled && m.stock <= m.threshold"> 低</small>
          </td>
          <td>{{ m.threshold }}</td>
        </tr>
      </tbody>
    </table>
    <p v-else>
      {{
        answer.stock
          ? "未找到符合条件的物资。"
          : "没有可用的领料记录，暂时无法推断需要的材料。"
      }}
    </p>
    <small v-if="!answer.stock && parts.length"
      >按历史用量列出前 10
      种。实际备料请根据现场情况确认，查询不会扣减库存。</small
    >
    <small v-if="answer.moreStock">仅显示前 20 种物资。</small>
  </template>
</template>
<style scoped>
p,
.record,
.categories,
.bar {
  font-size: 13px;
  line-height: 1.7;
}
.note {
  margin: 12px 0;
}
.record {
  display: grid;
  text-align: left;
  justify-content: stretch;
  gap: 5px;
  width: 100%;
  border-block-end: 1px solid var(--border);
  padding: 12px 0;
}
.record.personalRecord {
  border: 1px solid var(--rule);
  padding: 13px 15px;
  margin-bottom: 14px;
  border-radius: 11px;
}
.visitOrder {
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: var(--pine);
  border-top: 1px solid var(--rule);
  padding-top: 9px;
  margin-top: 6px;
}
.record strong {
  font-size: 14px;
  font-weight: 550;
}
.record:hover strong {
  color: var(--pine);
}
.across,
.categories {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}
.categories {
  flex-wrap: wrap;
  justify-content: start;
  gap: 8px 18px;
}
h3 {
  font-size: 15px;
  margin: 18px 0 9px;
}
small {
  color: var(--muted-foreground);
  font-size: 12px;
  font-weight: 400;
}
svg {
  display: inline;
  width: 15px;
  height: 15px;
}
.draft {
  border-left: 3px solid var(--pine);
  padding-left: 14px;
}
.draft p {
  margin-bottom: 8px;
}
table {
  width: 100%;
  font-size: 13px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
th,
td {
  padding: 5px 4px;
  border-bottom: 1px solid var(--border);
  font-weight: 400;
}
th {
  color: var(--muted-foreground);
  font-size: 12px;
}
tr > :first-child {
  text-align: left;
  max-width: 145px;
}
.warn,
.warn small {
  color: var(--destructive);
}
.facts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px 4px;
  margin: 14px 0;
  padding: 13px 0;
  border-block: 1px solid var(--border);
}
.facts strong {
  display: block;
  font-size: 19px;
  line-height: 1.4;
  font-weight: 600;
}
.bar {
  display: grid;
  grid-template-columns: 30% 1fr 32px;
  align-items: center;
  gap: 10px;
  padding: 3px 0;
}
.bar div {
  background: var(--accent);
  border-radius: 2px;
  overflow: hidden;
}
.bar i {
  height: 7px;
  background: var(--pine);
  display: block;
}
.bar b {
  text-align: right;
  font-variant-numeric: tabular-nums;
}
</style>
