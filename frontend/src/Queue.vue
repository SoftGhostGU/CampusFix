<script setup>
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Popover,
  PopoverTrigger,
  PopoverContent,
} from "@/components/ui/popover";
import { Skeleton } from "@/components/ui/skeleton";
import { computed, ref, watch, onMounted, onUnmounted, nextTick } from "vue";
import { useEventListener } from "@vueuse/core";
import { useRoute, useRouter } from "vue-router";
import {
  Plus,
  Search,
  ChevronLeft,
  ChevronRight,
  ArrowDownWideNarrow,
  ArrowUpNarrowWide,
  CalendarDays,
  ChevronDown,
  Building2,
  SlidersHorizontal,
  RotateCcw,
  RefreshCw,
} from "lucide-vue-next";
import { api, labels, useSession, title, stamp, day, message } from "./shared";
import { onOrderChange } from "./live";
import Detail from "./Detail.vue";
import DispatchPanel from "./DispatchPanel.vue";
import Status from "./Status.vue";
const s = useSession(),
  route = useRoute(),
  router = useRouter();
const filters = computed(() => route.query),
  selected = computed(() => route.params.id);
const page = computed(() => Number(filters.value.page) || 1),
  size = computed(() => Number(filters.value.size) || 10);
const data = ref({ items: [], total: 0, statusCounts: {} }),
  search = ref(filters.value.q || ""),
  busy = ref(false),
  error = ref("");
const pages = computed(() =>
  Math.max(1, Math.ceil(data.value.total / size.value)),
);
const ALL = Object.values,
  counts = computed(() => data.value.statusCounts);
const count = (state) =>
  state
    ? counts.value[state] || 0
    : ALL(counts.value).reduce((a, v) => a + v, 0);
const views = computed(() =>
  s.admin
    ? { "": "全部", ...labels }
    : {
        "": "全部",
        "PENDING,ASSIGNED,IN_PROGRESS": "进行中",
        "COMPLETED,CANCELED": "已结束",
      },
);
const viewCount = (v) =>
  v ? v.split(",").reduce((a, k) => a + count(k), 0) : count("");
let current = 0,
  timer;
async function load() {
  const token = ++current;
  busy.value = true;
  error.value = "";
  try {
    const res = await api.get("/repair_orders", {
      params: { ...filters.value, size: size.value, page: page.value },
    });
    if (token !== current) return;
    data.value = res.data;
    if (page.value > pages.value) update({ page: pages.value });
  } catch (e) {
    if (token === current) error.value = message(e);
  } finally {
    if (token === current) busy.value = false;
  }
}
watch(
  () => JSON.stringify(route.query),
  () => {
    clearTimeout(timer);
    search.value = route.query.q || "";
    load();
  },
  { immediate: true },
);
onOrderChange(load);
onMounted(() => window.addEventListener("focus", load));
onUnmounted(() => {
  clearTimeout(timer);
  window.removeEventListener("focus", load);
});
function update(patch, reset = false) {
  const query = { ...(reset ? {} : filters.value), page: 1, ...patch };
  for (const k in query)
    if (!query[k] || (k === "page" && +query[k] === 1)) delete query[k];
  router.replace({ path: s.home, query });
}
function type() {
  clearTimeout(timer);
  timer = setTimeout(() => update({ q: search.value.trim() }), 300);
}
function open(o) {
  router[selected.value ? "replace" : "push"]({
    path: s.home + "/" + o.id,
    query: filters.value,
  });
}
const range = ref(false),
  dateFrom = ref(""),
  dateTo = ref("");
function setDate(days) {
  const from = days ? day(days - 1) : dateFrom.value,
    to = days ? day() : dateTo.value;
  update({ from, to });
  range.value = false;
}
useEventListener(
  window,
  "keydown",
  (event) => {
    if (event.key !== "Escape" || event.isComposing || event.repeat) return;
    if (document.querySelector("dialog[open]")) return;
    if (selected.value && !range.value && !event.defaultPrevented) close();
  },
  { capture: true },
);
async function close() {
  const id = selected.value;
  await router.replace({ path: s.home, query: route.query });
  await nextTick();
  document.getElementById("row" + id)?.focus({ preventScroll: true });
}
function act(o) {
  if (o.status === "PENDING") return "审核派单";
  if (o.assignee_id === s.user.id) {
    if (o.status === "ASSIGNED") return "接单";
    if (o.status === "IN_PROGRESS") return "填写结果";
  }
  return "详情";
}
</script>
<template>
  <main :class="['workspace', { split: selected }]">
    <section class="queue">
      <div class="heading">
        <h1>
          {{ s.admin ? "维修工单" : "我的报修" }}
          <span class="qty">{{ data.total }}</span>
        </h1>
        <button
          v-if="s.admin"
          class="risk"
          :aria-pressed="filters.attention === 'risk'"
          @click="update({ attention: filters.attention ? '' : 'risk' })"
        >
          时限预警
        </button>
        <DispatchPanel v-if="s.admin" @assigned="load" />
        <button
          v-if="s.admin"
          class="refresh"
          @click="load"
          aria-label="刷新工单"
        >
          <RefreshCw :class="{ spin: busy }" />刷新
        </button>
        <RouterLink v-else to="/my/orders/new" class="primary"
          ><Plus />我要报修</RouterLink
        >
      </div>
      <div class="tabs">
        <button
          v-for="(label, v) in views"
          :key="v"
          :aria-pressed="(filters.status || '') === v"
          @click="update({ status: v })"
        >
          {{ label }}<span>{{ viewCount(v) }}</span>
        </button>
      </div>
      <div class="tools">
        <label class="keyword"
          ><Search /><Input
            v-model="search"
            type="search"
            placeholder="搜索工单号或故障描述"
            aria-label="搜索工单号或故障描述"
            @input="type"
            @keyup.enter="update({ q: search.trim() })"
        /></label>
        <label class="pick" v-if="s.admin"
          ><Building2 /><select
            aria-label="楼栋"
            :value="filters.building || ''"
            @change="update({ building: $event.target.value })"
          >
            <option value="">全部楼栋</option>
            <option v-for="v in s.options.buildings" :key="v">
              {{ v }}
            </option></select
          ><ChevronDown
        /></label>
        <label class="pick"
          ><SlidersHorizontal /><select
            aria-label="故障类型"
            :value="filters.category || ''"
            @change="update({ category: $event.target.value })"
          >
            <option value="">故障类型</option>
            <option v-for="v in s.options.categories" :key="v">
              {{ v }}
            </option></select
          ><ChevronDown
        /></label>
        <Popover v-model:open="range">
          <PopoverTrigger as-child
            ><Button variant="outline" class="dates"
              ><CalendarDays />{{
                filters.from
                  ? filters.from.slice(5) + " 至 " + filters.to?.slice(5)
                  : "提交日期"
              }}<ChevronDown /></Button></PopoverTrigger
          ><PopoverContent class="calendar" align="end" :collision-padding="12">
            <form @submit.prevent="setDate(0)">
              <div>
                <button type="button" @click="setDate(7)">近 7 天</button
                ><button type="button" @click="setDate(30)">近 30 天</button>
              </div>
              <label
                >从<input type="date" v-model="dateFrom" :max="dateTo" required
              /></label>
              <label
                >至<input type="date" v-model="dateTo" :min="dateFrom" required
              /></label>
              <Button class="primary" type="submit">应用</Button>
            </form>
          </PopoverContent></Popover
        >
        <button
          title="重置筛选"
          aria-label="重置筛选"
          class="reset"
          @click="
            search = '';
            update({ assignedToMe: filters.assignedToMe }, true);
          "
        >
          <RotateCcw />
        </button>
        <button
          class="sort"
          aria-label="切换提交时间排序"
          @click="update({ sort: filters.sort === 'asc' ? '' : 'asc' })"
        >
          <ArrowUpNarrowWide
            v-if="filters.sort === 'asc'"
          /><ArrowDownWideNarrow v-else /><span>{{
            filters.sort === "asc" ? "最早提交" : "最新提交"
          }}</span>
        </button>
      </div>
      <div v-if="busy && !data.items.length" class="loading">
        <Skeleton v-for="i in 5" :key="i" class="h-12 w-full" />
      </div>
      <div v-else-if="error" class="empty">
        {{ error }}<button @click="load">重试</button>
      </div>
      <div v-else-if="!data.items.length" class="empty">
        {{ busy ? "正在加载工单…" : "没有匹配的报修记录"
        }}<button v-if="!busy" @click="update({}, true)">清除筛选</button>
      </div>
      <div class="records" v-else>
        <div class="row columns">
          <span>故障描述</span><span>报修位置</span><span>状态</span
          ><span class="person">处理人</span><span>提交时间</span
          ><span class="action">操作</span>
        </div>
        <button
          v-for="o in data.items"
          :id="'row' + o.id"
          :key="o.id"
          class="row ticket"
          :aria-current="Number(selected) === o.id"
          @click="open(o)"
        >
          <span class="subject"
            ><strong>{{ title(o) }}</strong
            ><small
              >{{ o.orderNo }}
              <b v-if="s.admin && o.attention" :class="o.attention">{{
                o.attention === "soon" ? "即将超时" : "已超时"
              }}</b></small
            ></span
          >
          <span class="place">{{ o.building }} · {{ o.room }}</span>
          <Status
            :state="o.status"
            :pending-review="!s.admin && o.status === 'COMPLETED' && !o.rating"
          />
          <span class="person" :class="{ muted: !o.assignee }">{{
            o.assignee || "未指派"
          }}</span>
          <time>{{ stamp(o.created_time) }}</time>
          <span class="action"
            >{{
              s.admin
                ? act(o)
                : o.status === "COMPLETED" && !o.rating
                  ? "去评价"
                  : "详情"
            }}<ChevronRight
          /></span>
        </button>
      </div>
      <div class="pagination" v-if="data.total">
        <span>共 {{ data.total }} 条</span>
        <select
          aria-label="每页条数"
          :value="size"
          @change="update({ size: $event.target.value })"
        >
          <option v-for="n in [5, 10, 20]" :value="n" :key="n">
            {{ n }} 条 / 页
          </option>
        </select>
        <button
          aria-label="上一页"
          :disabled="page <= 1"
          @click="update({ page: page - 1 })"
        >
          <ChevronLeft />
        </button>
        <span>{{ page }} / {{ pages }}</span>
        <button
          aria-label="下一页"
          :disabled="page >= pages"
          @click="update({ page: page + 1 })"
        >
          <ChevronRight />
        </button>
      </div>
    </section>
    <Detail
      v-if="selected && s.admin"
      :key="selected"
      @close="close"
      @changed="load"
    />
  </main>
</template>
<style scoped>
.risk {
  margin-left: auto;
  font-size: 13px;
  color: var(--muted-foreground);
  padding: 4px 8px;
  border-radius: 5px;
}
.risk[aria-pressed="true"] {
  background: #fff1dc;
  color: #82430a;
}
.overdue,
.soon {
  font-size: 11px;
  font-weight: 500;
  margin-left: 3px;
}
.overdue {
  color: var(--destructive);
}
.soon {
  color: #a56100;
}
@media (max-width: 480px) {
  .heading {
    gap: 4px;
  }
  .risk {
    padding: 3px;
  }
}
</style>
