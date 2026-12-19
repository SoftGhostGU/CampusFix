<script setup>
import { matchesBuilding } from "./campus";
import LocationOptions from "./LocationOptions.vue";
import { computed, ref, onMounted, watch, nextTick } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  Printer,
  Plus,
  Search,
  ArrowUpRight,
  RefreshCw,
  Download,
} from "lucide-vue-next";
import QRCode from "qrcode";
import { Button } from "@/components/ui/button";
import { api, useSession, toast, stamp, message } from "./shared";
import { onOrderChange } from "./live";
import Status from "./Status.vue";
import "./admin.css";
const route = useRoute(),
  router = useRouter(),
  session = useSession();
const assets = ref([]),
  history = ref([]),
  search = ref(""),
  building = ref(""),
  filter = ref(""),
  selected = ref(null);
const form = ref(null),
  dialog = ref(null),
  panel = ref(null),
  busy = ref(false),
  error = ref(""),
  saveError = ref(""),
  historyError = ref(""),
  qr = ref("");
const states = { ACTIVE: "可报修", PAUSED: "已停用", RETIRED: "已报废" };
const rows = computed(() =>
  assets.value.filter(
    (a) =>
      matchesBuilding(a.building, building.value) &&
      (!filter.value || a.state === filter.value) &&
      [a.name, a.code, a.room, a.building].some((value) =>
        value.toLowerCase().includes(search.value.trim().toLowerCase()),
      ),
  ),
);
const item = computed(
  () => rows.value.find((a) => a.id === selected.value) || rows.value[0],
);
const link = computed(() =>
  item.value
    ? location.origin +
      "/my/orders/new?asset=" +
      encodeURIComponent(item.value.code)
    : "",
);
const localHost = ["127.0.0.1", "localhost", "[::1]"].includes(
  location.hostname,
);
const amount = (v) => Number(v).toFixed(2);
const page = ref(1);
const visible = computed(() =>
  rows.value.slice((page.value - 1) * 12, page.value * 12),
);
watch([search, building, filter], () => {
  page.value = 1;
  selected.value = null;
});
let revision = 0;
async function load() {
  const token = ++revision;
  try {
    const list = (await api.get("/admin/assets")).data;
    if (token !== revision) return;
    const first = !assets.value.length;
    assets.value = list;
    if (first && route.query.code) {
      const i = list.findIndex((a) => a.code === route.query.code);
      if (i >= 0) {
        selected.value = list[i].id;
        page.value = Math.floor(i / 12) + 1;
      }
    }
    if (!visible.value.length) page.value = 1;
    error.value = "";
  } catch (e) {
    if (token === revision) error.value = message(e);
  }
}
watch(item, async (a, old, cleanup) => {
  let current = true;
  cleanup(() => (current = false));
  history.value = [];
  historyError.value = "";
  if (!a) return;
  try {
    const result = await api.get("/admin/assets/" + a.id + "/history");
    if (current) history.value = result.data;
  } catch (e) {
    if (current) historyError.value = message(e);
  }
});
watch(link, async (value) => {
  qr.value = "";
  if (!value) return;
  const uri = await QRCode.toDataURL(value, {
    width: 420,
    margin: 4,
    errorCorrectionLevel: "M",
  });
  if (value === link.value) qr.value = uri;
});
watch(
  () => route.query.code,
  (code) => {
    if (!code || code === item.value?.code) return;
    const i = assets.value.findIndex((a) => a.code === code);
    if (i < 0) return;
    search.value = filter.value = building.value = "";
    nextTick(() => {
      page.value = Math.floor(i / 12) + 1;
      selected.value = assets.value[i].id;
    });
  },
);
onMounted(load);
onOrderChange(load);
function select(a) {
  selected.value = a.id;
  router.replace({ query: { code: a.code } });
  if (matchMedia("(max-width: 1100px)").matches)
    panel.value?.scrollIntoView({ block: "start" });
}
function turn(n) {
  page.value = n;
  selected.value = visible.value[0]?.id;
}
async function edit(a) {
  form.value = a
    ? { ...a }
    : {
        code: "",
        name: "",
        building: "",
        room: "",
        category: "",
        state: "ACTIVE",
      };
  saveError.value = "";
  await nextTick();
  dialog.value.showModal();
}
async function save() {
  if (busy.value) return;
  const {
    code,
    name,
    building: b,
    room,
    category,
    state,
    version,
    id,
  } = form.value;
  if (
    state === "RETIRED" &&
    !confirm("报废后将保留履历，不能恢复报修。确认报废？")
  )
    return;
  busy.value = true;
  try {
    const data = {
      code: code.toUpperCase(),
      name,
      building: b,
      room,
      category,
      state,
      version,
    };
    let result = id;
    if (id) await api.put("/admin/assets/" + id, data);
    else result = (await api.post("/admin/assets", data)).data.id;
    dialog.value.close();
    search.value = building.value = filter.value = "";
    await load();
    const index = assets.value.findIndex((a) => a.id === result);
    if (index >= 0) {
      page.value = Math.floor(index / 12) + 1;
      select(assets.value[index]);
    }
    toast("设备档案已保存");
  } catch (e) {
    saveError.value = message(e);
  } finally {
    busy.value = false;
  }
}
function printLabel() {
  window.print();
}
</script>
<template>
  <main class="management register">
    <div class="heading">
      <h1>
        设备档案 <span class="qty">{{ assets.length }}</span>
      </h1>
      <div class="line">
        <button aria-label="刷新设备" @click="load"><RefreshCw /></button>
        <Button class="primary" @click="edit()"><Plus />登记设备</Button>
      </div>
    </div>
    <div class="line filters">
      <label class="searchAsset"
        ><Search /><input
          v-model="search"
          type="search"
          placeholder="搜索设备、编号或位置"
          aria-label="搜索设备"
      /></label>
      <select v-model="building" aria-label="楼栋筛选">
        <LocationOptions filter :buildings="session.options.buildings" />
      </select>
      <select v-model="filter" aria-label="设备状态">
        <option value="">全部状态</option>
        <option v-for="(label, key) in states" :value="key" :key="key">
          {{ label }}
        </option>
      </select>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <div v-else class="assetLayout">
      <section>
        <div class="scrollTable">
          <table aria-label="设备台账">
            <thead>
              <tr>
                <th>设备 / 编号</th>
                <th>所在位置</th>
                <th>状态</th>
                <th class="money">完工次数</th>
                <th class="money">材料费（元）</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="a in visible"
                :key="a.id"
                :class="{ chosen: item?.id === a.id }"
                @click="select(a)"
              >
                <td>
                  <button :aria-current="item?.id === a.id">
                    {{ a.name }}<small>{{ a.code }}</small>
                  </button>
                </td>
                <td>
                  {{ a.building }}<small>{{ a.room }}</small>
                </td>
                <td>
                  <span :class="['availability', a.state]">{{
                    states[a.state]
                  }}</span><small v-if="a.openCount"
                    >{{ a.openCount }} 单处理中</small
                  >
                </td>
                <td class="money">{{ a.finished }}</td>
                <td class="money">{{ amount(a.cost) }}</td>
              </tr>
              <tr v-if="!visible.length">
                <td colspan="5" class="emptyLine">没有匹配的设备</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="line pager">
          <small>共 {{ rows.length }} 台</small
          ><template v-if="rows.length > 12"
            ><button :disabled="page === 1" @click="turn(page - 1)">
              上一页</button
            >{{ page }} / {{ Math.ceil(rows.length / 12)
            }}<button
              :disabled="page * 12 >= rows.length"
              @click="turn(page + 1)"
            >
              下一页
            </button></template
          >
        </div>
      </section>
      <aside ref="panel" v-if="item" class="assetPanel">
        <div class="line">
          <h2>设备标签</h2>
          <button v-if="item.state !== 'RETIRED'" @click="edit(item)">
            编辑档案
          </button>
        </div>
        <div class="assetLabel">
          <header>CampusFix <span>华师大设备</span></header>
          <div class="sticker">
            <div>
              <strong>{{ item.name }}</strong>
              <p>{{ item.building }} / {{ item.room }}</p>
              <p>{{ item.category }}</p>
              <b>{{ item.code }}</b>
            </div>
            <img v-if="qr" :src="qr" alt="报修二维码" />
          </div>
        </div>
        <div class="line labelActions">
          <button :disabled="!qr" @click="printLabel">
            <Printer />打印标签
          </button>
          <a v-if="qr" :href="qr" :download="item.code + '.png'"
            ><Download />下载二维码</a
          >
        </div>
        <p
          class="hint"
          v-if="
            item.state !== 'ACTIVE' ||
            !session.options.activeBuildings.includes(item.building) ||
            !session.options.activeCategories.includes(item.category)
          "
        >
          当前设备、楼栋或分类已停用，暂不接受扫码报修。
        </p>
        <p class="hint" v-else-if="localHost">
          二维码指向本机。手机扫码请从手机可访问的站点打印，或在报修页输入设备编号。
        </p>
        <div class="line historyHead">
          <h2>维修履历</h2>
          <small>累计材料费 ¥{{ amount(item.cost) }}</small>
        </div>
        <p v-if="historyError" role="alert" class="error">{{ historyError }}</p>
        <p class="hint" v-else-if="!history.length">尚未关联工单</p>
        <RouterLink
          class="repair"
          v-for="o in history"
          :key="o.id"
          :to="'/admin/orders/' + o.id"
        >
          <div class="line">
            <Status :state="o.status" /><small>{{
              stamp(o.created_time)
            }}</small>
          </div>
          <strong>{{ o.description }} <ArrowUpRight /></strong>
          <p v-if="o.result_desc">{{ o.result_desc }}</p>
          <small
            >{{ o.building }} / {{ o.room }} · {{ o.assignee || "未派单" }} ·
            ¥{{ amount(o.cost) }}</small
          >
        </RouterLink>
      </aside>
    </div>
    <dialog
      ref="dialog"
      class="assetEditor"
      aria-labelledby="assetTitle"
      @cancel="busy && $event.preventDefault()"
    >
      <form v-if="form" @submit.prevent="save">
        <h2 id="assetTitle">{{ form.id ? "编辑档案" : "登记设备" }}</h2>
        <label
          >设备编号<input
            v-model.trim="form.code"
            required
            maxlength="24"
            pattern="[a-zA-Z0-9][a-zA-Z0-9\-]{2,23}"
            placeholder="例如 AC-013"
            :readonly="!!form.id"
        /></label>
        <label
          >设备名称<input v-model.trim="form.name" required maxlength="48"
        /></label>
        <label
          >楼栋<select v-model="form.building" required>
            <LocationOptions
              :buildings="session.options.buildings"
              :active="session.options.activeBuildings"
              :current="item?.building"
            /></select
        ></label>
        <label
          >房间号或公共区域<input
            v-model.trim="form.room"
            required
            maxlength="20"
        /></label>
        <label
          >故障类型<select v-model="form.category" required>
            <option value="" disabled>选择类型</option>
            <option
              v-for="c in session.options.categories"
              :key="c"
              :disabled="
                !session.options.activeCategories.includes(c) &&
                c !== item?.category
              "
            >
              {{ c }}
            </option>
          </select></label
        >
        <label v-if="form.id"
          >状态<select v-model="form.state">
            <option v-for="(label, key) in states" :key="key" :value="key">
              {{ label }}
            </option>
          </select></label
        >
        <p role="alert" v-if="saveError" class="error">{{ saveError }}</p>
        <div class="line">
          <button type="button" @click="dialog.close()" :disabled="busy">
            取消</button
          ><Button class="primary" type="submit" :disabled="busy"
            >保存档案</Button
          >
        </div>
      </form>
    </dialog>
  </main>
</template>
<style scoped>
.assetLayout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) clamp(310px, 26vw, 385px);
  gap: clamp(18px, 2.5vw, 40px);
  margin-top: 20px;
}
.register .scrollTable {
  margin: 0;
}
.assetLayout > section {
  min-width: 0;
}
.searchAsset {
  display: flex;
  align-items: center;
  position: relative;
  max-width: 100%;
}
.searchAsset svg {
  position: absolute;
  left: 10px;
  width: 15px;
  color: var(--muted-foreground);
}
.register .searchAsset input {
  padding-left: 32px;
}
.filters select {
  width: auto;
}
.register td {
  cursor: pointer;
}
.register td small {
  display: block;
  margin-top: 3px;
  font-weight: 400;
}
.register td button {
  display: block;
  text-align: left;
  font-weight: 600;
  color: var(--foreground);
  max-width: 18em;
  white-space: normal;
  overflow-wrap: anywhere;
}
.register tr.chosen {
  background: var(--accent);
  box-shadow: inset 3px 0 var(--pine);
}
.availability::before {
  content: "";
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-right: 6px;
  vertical-align: 2px;
  border-radius: 50%;
  background: var(--muted-foreground);
}
.availability.ACTIVE::before {
  background: #2c8b5c;
}
.availability.PAUSED::before {
  background: #bf791e;
}
.assetPanel {
  min-width: 0;
}
.assetPanel .line {
  justify-content: space-between;
}
.register h2 {
  margin: 0;
}
.assetLabel {
  background: white;
  color: #1b352d;
  border: 1px solid #bbc7c2;
  border-radius: 7px;
  margin: 10px 0;
  overflow: hidden;
}
.assetLabel header {
  display: flex;
  justify-content: space-between;
  padding: 7px 14px;
  color: white;
  background: #244b3b;
  font-weight: 650;
  letter-spacing: 0.02em;
  print-color-adjust: exact;
}
.sticker {
  display: grid;
  grid-template-columns: 1fr 112px;
  align-items: center;
  padding: 8px 4px 8px 14px;
  overflow-wrap: anywhere;
}
.sticker b {
  font-size: 15px;
  font-family: var(--num);
  letter-spacing: 0.06em;
  display: block;
  margin-top: 8px;
}
.sticker strong {
  font-size: 16px;
}
.sticker p {
  font-size: 12px;
  margin-top: 3px;
}
.register .labelActions {
  justify-content: flex-start;
  gap: 20px;
  margin-bottom: 8px;
}
.register .labelActions a,
.register a.repair {
  text-decoration: none;
}
.labelActions svg {
  width: 15px;
}
.historyHead {
  padding: 22px 0 14px;
  margin-top: 18px;
  border-top: 1px solid var(--rule);
}
.register a.repair {
  display: grid;
  justify-content: stretch;
  gap: 6px;
  padding: 12px 0;
  color: inherit;
  border-top: 1px solid var(--rule);
  overflow-wrap: anywhere;
}
.repair strong svg {
  display: inline;
  width: 15px;
}
.assetEditor {
  margin: auto;
  padding: 24px;
  background: var(--card);
  color: inherit;
  border-radius: 12px;
  width: min(410px, 94vw);
  border: 1px solid var(--rule);
}
.assetEditor::backdrop {
  background: #0b211d59;
}
.assetEditor form,
.assetEditor label {
  display: grid;
  gap: 6px;
}
.assetEditor form {
  gap: 12px;
}
.assetEditor .line {
  justify-content: flex-end;
}
.assetEditor input,
.assetEditor select {
  width: 100%;
}
@container page (max-width: 960px) {
  .assetLayout {
    grid-template-columns: minmax(0, 1fr);
  }
  .assetPanel {
    max-width: 520px;
    scroll-margin-top: 20px;
  }
}
@media (max-width: 650px) {
  .filters .searchAsset,
  .filters input[type="search"] {
    width: 100%;
  }
  .register :is(th, td) {
    padding: 8px;
  }
  .register td button {
    max-width: 7em;
  }
  .register :is(th, td):nth-child(n + 4) {
    display: none;
  }
  .register td:nth-child(2) {
    max-width: 8em;
    white-space: normal;
    overflow-wrap: anywhere;
  }
}
@media print {
  :global(.office:has(.register) .rail),
  :global(body:has(.register) .toast),
  .register > :not(.assetLayout),
  .assetLayout > section,
  .assetPanel > :not(.assetLabel) {
    display: none !important;
  }
  :global(.office:has(.register)),
  .register,
  .assetLayout {
    display: block;
    min-height: 0;
    padding: 0;
    margin: 0;
  }
  .assetLabel {
    position: fixed;
    top: 0;
    left: 0;
    width: 95mm;
    margin: 0;
    break-inside: avoid;
  }
}
</style>
