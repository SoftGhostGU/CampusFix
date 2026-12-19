<script setup>
import LocationOptions from "./LocationOptions.vue";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Popover,
  PopoverTrigger,
  PopoverContent,
} from "@/components/ui/popover";
import { Skeleton } from "@/components/ui/skeleton";
import {
  inject,
  computed,
  ref,
  watch,
  onMounted,
  onUnmounted,
  nextTick,
} from "vue";
import { useEventListener } from "@vueuse/core";
import { useRoute, useRouter } from "vue-router";
import {
  Plus,
  X,
  Check,
  MessagesSquare,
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
  AlarmClock,
  ScanLine,
  UserRound,
  MapPin,
  Wrench,
  RefreshCw,
} from "lucide-vue-next";
import { api, labels, useSession, title, stamp, day, message } from "./shared";
import { onOrderChange } from "./live";
import OrderProgress from "./OrderProgress.vue";
import { deadline } from "./deadline";
import Detail from "./Detail.vue";
const openAssistant = inject("openAssistant");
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
    ? {
        "": "全部",
        PENDING: labels.PENDING,
        ASSIGNED: labels.ASSIGNED,
        IN_PROGRESS: labels.IN_PROGRESS,
        RETURNED: labels.RETURNED,
        COMPLETED: labels.COMPLETED,
        CANCELED: labels.CANCELED,
      }
    : {
        "": "全部",
        "PENDING,RETURNED,ASSIGNED,IN_PROGRESS": "进行中",
        REVIEW: "待评价",
        "COMPLETED,CANCELED": "已结束",
      },
);
const viewCount = (v) =>
  v === "REVIEW"
    ? data.value.reviewCount || 0
    : v
      ? v.split(",").reduce((a, k) => a + count(k), 0)
      : count("");
const currentOrder = computed(() => data.value.featured);
const pageNumbers = computed(() => {
  const first = Math.max(1, Math.min(page.value - 2, pages.value - 4));
  return Array.from({ length: Math.min(5, pages.value) }, (_, j) => first + j);
});
const clock = ref(Date.now());
const ticker = setInterval(() => {
  clock.value = Date.now();
}, 30000);
onUnmounted(() => clearInterval(ticker));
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
    clock.value = Date.now();
    data.value = res.data;
    if (page.value > pages.value) {
      const query = { ...filters.value, page: pages.value };
      if (pages.value === 1) delete query.page;
      await router.replace({ path: route.path, query });
    }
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
const rowIndex = computed(() =>
  data.value.items.findIndex((o) => o.id === Number(selected.value)),
);
function open(o) {
  router[selected.value ? "replace" : "push"]({
    path: s.home + "/" + o.id,
    query: filters.value,
  });
}
const sorting = ref(false);
const moved = ref("");
const switched = ref(false);
const lastIndex = ref(0);
watch(selected, (id, previous) => {
  moved.value = "";
  switched.value = Boolean(previous && id);
  lastIndex.value = Math.max(0, rowIndex.value);
});
watch(
  rowIndex,
  (index) => {
    if (index >= 0) lastIndex.value = index;
  },
  { immediate: true },
);
const following = computed(() => {
  if (busy.value || error.value || rowIndex.value !== -1) return null;
  return data.value.items[lastIndex.value] || data.value.items[0];
});
function changed(action) {
  if (action === "complete") {
    const { status, attention } = filters.value;
    if (status && !status.split(",").includes("COMPLETED"))
      moved.value = views.value[status] || "当前筛选";
    else if (attention === "risk") moved.value = "时限预警";
  }
  load();
}
const chips = computed(() => {
  const f = filters.value;
  const items = [];
  if (f.q) items.push(["q", "搜索 “" + f.q + "”"]);
  if (f.building) items.push(["building", f.building]);
  if (f.category) items.push(["category", f.category]);
  if (f.status)
    items.push([
      "status",
      f.status
        .split(",")
        .map((v) => labels[v] || v)
        .join("、"),
    ]);
  if (f.from || f.to)
    items.push(["date", (f.from || "不限") + " 至 " + (f.to || "不限")]);
  if (f.assignedToMe === "true") items.push(["assignedToMe", "分给我的"]);
  if (f.attention === "risk") items.push(["attention", "时限预警"]);
  return items;
});
function removeFilter(key) {
  if (key === "date") dateFrom.value = dateTo.value = "";
  update(key === "date" ? { from: "", to: "" } : { [key]: "" });
}
function sortBy(sort) {
  sorting.value = false;
  update({ sort });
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
    if (
      event.key === "/" &&
      !event.metaKey &&
      !event.ctrlKey &&
      !event.altKey &&
      !event.target.closest("input,textarea,select,[contenteditable],dialog") &&
      !document.querySelector("dialog[open]")
    ) {
      const input = document.querySelector(".keyword input");
      if (input?.offsetWidth) {
        event.preventDefault();
        input.focus();
      }
      return;
    }
    if (event.key !== "Escape" || event.isComposing || event.repeat) return;
    if (document.querySelector("dialog[open]")) return;
    if (
      selected.value &&
      !range.value &&
      !sorting.value &&
      !event.defaultPrevented
    )
      close();
  },
  { capture: true },
);
async function close() {
  const id = selected.value;
  await router.replace({ path: s.home, query: route.query });
  await nextTick();
  document.getElementById("row" + id)?.focus({ preventScroll: true });
}
const nextStep = {
  PENDING: "等待审核",
  RETURNED: "请补充说明",
  ASSIGNED: "等待接单",
  IN_PROGRESS: "等待完工",
};
function act(o) {
  if (o.status === "PENDING") return "审核派单";
  if (o.status === "ASSIGNED" && o.assignee_id !== s.user.id) return "改派";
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
        <div class="queueTitle">
          <h1>
            {{ s.admin ? "维修工单" : "我的报修" }}
          </h1>
          <p v-if="!s.admin">
            {{ s.user.name }}，{{
              viewCount("PENDING,RETURNED,ASSIGNED,IN_PROGRESS")
            }}
            单进行中，{{ data.reviewCount || 0 }} 单待评价。
          </p>
        </div>
        <button
          v-if="s.admin"
          class="risk"
          :aria-pressed="filters.attention === 'risk'"
          @click="update({ attention: filters.attention ? '' : 'risk' })"
        >
          <AlarmClock />时限预警
          <b v-if="data.riskCount">{{ data.riskCount }}</b>
        </button>
        <button
          v-if="s.admin"
          class="assistLink launch"
          aria-label="智能调度"
          @click="openAssistant"
        >
          <MessagesSquare /><span>智能调度</span>
        </button>
        <button
          v-if="s.admin"
          class="refresh"
          @click="load"
          aria-label="刷新工单"
        >
          <RefreshCw :class="{ spin: busy }" />
        </button>
        <RouterLink v-else to="/my/orders/new" class="primary"
          ><Plus />我要报修</RouterLink
        >
        <RouterLink
          v-if="!s.admin"
          class="lookupButton"
          to="/my/orders/new?lookup=1"
          ><ScanLine />输入设备编号</RouterLink
        >
      </div>
      <div
        v-if="
          !s.admin && currentOrder && !error && !filters.status && page === 1
        "
        class="featured"
      >
        <img
          v-if="currentOrder.hasImage"
          :src="'/api/repair_orders/' + currentOrder.id + '/image'"
          alt="报修现场"
        />
        <div v-else class="placeholderPhoto"><Wrench /></div>
        <div class="featureText">
          <div class="featureTitle">
            <h2>{{ title(currentOrder) }}</h2>
            <Status :state="currentOrder.status" />
          </div>
          <small
            ><MapPin />{{ currentOrder.building }} ·
            {{ currentOrder.room }}</small
          >
          <p>
            {{
              currentOrder.assignee && currentOrder.status === "IN_PROGRESS"
                ? currentOrder.assignee + "已接单，正在处理。"
                : nextStep[currentOrder.status]
            }}
          </p>
        </div>
        <OrderProgress :state="currentOrder.status" />
        <button @click="open(currentOrder)">
          {{ currentOrder.status === "RETURNED" ? "补充材料" : "查看进度"
          }}<ChevronRight />
        </button>
      </div>
      <div class="queueControls">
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
              :placeholder="
                s.admin ? '搜索工单号、楼栋、房间或描述' : '搜索报修记录'
              "
              aria-label="搜索工单号或故障描述"
              @input="type"
              @keyup.enter="update({ q: search.trim() })"
            /><kbd aria-hidden="true">/</kbd></label
          >
          <label class="pick locationPick" v-if="s.admin"
            ><Building2 /><select
              aria-label="楼栋"
              :value="filters.building || ''"
              @change="update({ building: $event.target.value })"
            >
              <LocationOptions
                filter
                :buildings="s.options.buildings"
              /></select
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
            ><PopoverContent
              class="calendar"
              align="end"
              :collision-padding="12"
            >
              <form @submit.prevent="setDate(0)">
                <div>
                  <button type="button" @click="setDate(7)">近 7 天</button
                  ><button type="button" @click="setDate(30)">近 30 天</button>
                </div>
                <label
                  >从<input
                    type="date"
                    v-model="dateFrom"
                    :max="dateTo"
                    required
                /></label>
                <label
                  >至<input
                    type="date"
                    v-model="dateTo"
                    :min="dateFrom"
                    required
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
          <Popover v-if="s.admin" v-model:open="sorting">
            <PopoverTrigger as-child>
              <button
                class="sort"
                :aria-label="
                  '排序，当前' +
                  (filters.sort === 'asc' ? '最早提交' : '最新提交')
                "
              >
                <ArrowUpNarrowWide
                  v-if="filters.sort === 'asc'"
                /><ArrowDownWideNarrow v-else />排序<ChevronDown />
              </button>
            </PopoverTrigger>
            <PopoverContent class="sortMenu" align="end">
              <button
                v-for="(name, key) in { desc: '最新提交', asc: '最早提交' }"
                :key="key"
                :aria-pressed="(filters.sort || 'desc') === key"
                @click="sortBy(key === 'desc' ? '' : key)"
              >
                {{ name }}<Check v-if="(filters.sort || 'desc') === key" />
              </button>
            </PopoverContent>
          </Popover>
          <button
            v-else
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
      </div>
      <div
        v-if="s.admin && chips.length"
        class="activeFilters"
        aria-label="当前筛选"
      >
        <button
          v-for="[key, value] in chips"
          :key="key"
          :aria-label="'移除筛选 ' + value"
          @click="removeFilter(key)"
        >
          <span>{{ value }}</span><X />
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
          ><span v-if="s.admin" class="person">处理人</span
          ><span v-if="s.admin" class="limit">处理时限</span
          ><span class="submitted">提交时间</span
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
              <span v-if="!s.admin && nextStep[o.status]">
                · {{ nextStep[o.status] }}</span
              >
            </small></span
          >
          <span class="place" :title="o.building + ' · ' + o.room"
            >{{ o.building }}<small>{{ o.room }}</small></span
          >
          <Status
            :state="o.status"
            :pending-review="!s.admin && o.status === 'COMPLETED' && !o.rating"
          />
          <span v-if="s.admin" class="person" :class="{ muted: !o.assignee }">
            <span
              class="avatar"
              :class="{ other: o.assignee && o.assignee_id !== s.user.id }"
              ><template v-if="o.assignee">{{ o.assignee[0] }}</template
              ><UserRound v-else /></span
            >{{ o.assignee || "未指派" }}
          </span>
          <span
            v-if="s.admin"
            class="limit"
            :class="o.attention"
            :title="o.dueAt ? stamp(o.dueAt) : ''"
            ><AlarmClock v-if="o.attention" />{{ deadline(o, clock) }}</span
          >
          <time>{{ stamp(o.created_time) }}</time>
          <span class="action"
            >{{
              s.admin
                ? act(o)
                : o.status === "RETURNED"
                  ? "去补充"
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
        <span class="pageTotal">{{ page }} / {{ pages }}</span>
        <button
          v-for="n in pageNumbers"
          :key="n"
          :aria-label="'第 ' + n + ' 页'"
          class="pageNum"
          :aria-current="page === n ? 'page' : undefined"
          @click="update({ page: n })"
        >
          {{ n }}
        </button>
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
      :class="{ switched }"
      :moved="moved"
      :next-available="!!following"
      @continue="following && open(following)"
      :has-previous="rowIndex > 0"
      :has-next="rowIndex >= 0 && rowIndex < data.items.length - 1"
      @step="(offset) => open(data.items[rowIndex + offset])"
      @close="close"
      @changed="changed"
    />
  </main>
</template>
<style scoped>
.launch {
  border: 1px solid var(--rule);
  padding: 5px 10px;
  border-radius: 6px;
  background: var(--paper);
}
@media (max-width: 620px) {
  .launch span {
    display: none;
  }
  .launch {
    padding: 6px;
  }
}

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
.activeFilters {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin: -3px 0 12px;
}
.activeFilters button {
  max-width: 100%;
  background: var(--secondary);
  color: var(--secondary-foreground);
  padding: 4px 8px;
  font-size: 13px;
  gap: 6px;
  border-radius: 6px;
}
.activeFilters button:hover {
  background: var(--accent);
}
.activeFilters span {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.activeFilters svg,
.sortMenu svg {
  width: 14px;
  height: 14px;
}
.office .tools .sort {
  font-size: 13px;
  gap: 4px;
  color: var(--foreground);
  white-space: nowrap;
}
.sortMenu {
  width: 146px;
  padding: 5px;
}
.sortMenu button {
  font-size: 14px;
  width: 100%;
  padding: 9px 10px;
  justify-content: space-between;
  border-radius: 5px;
}
.sortMenu button:hover,
.sortMenu button[aria-pressed="true"] {
  background: var(--accent);
  color: var(--pine);
}
</style>
