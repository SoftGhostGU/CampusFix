<script setup>
import { campusOf, groups, projects, equipmentProjects } from "./campus";
import LocationOptions from "./LocationOptions.vue";
import { computed, nextTick } from "vue";
import { useMediaQuery } from "@vueuse/core";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Input } from "@/components/ui/input";
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";
import { inject, ref, watch, reactive, onMounted } from "vue";
import PhotoPicker from "./PhotoPicker.vue";
import DraftAssistant from "./DraftAssistant.vue";
import { useRouter } from "vue-router";
import { useDraftGuard } from "./useDraftGuard";
import {
  MessagesSquare,
  ArrowLeft,
  ScanLine,
  LockKeyhole,
  Check,
  MapPin,
  University,
  DoorClosed,
  FileText,
  Send,
  LoaderCircle,
} from "lucide-vue-next";
import { api, icons, message, useSession, toast } from "./shared";
const openAssistant = inject("openAssistant");
const s = useSession(),
  router = useRouter();
const priorities = { P0: "紧急", P1: "较高", P2: "普通", P3: "较低" };
function responseTime(r) {
  return r.response_minutes % 60
    ? r.response_minutes + " 分钟"
    : r.response_minutes / 60 + " 小时";
}
const fields = reactive({
  priority: "P2",
  category: "",
  building: "",
  room: "",
  description: "",
});
const campus = ref("");
const locations = computed(() => groups(s.options.activeBuildings));
const choices = computed(() =>
  campus.value
    ? locations.value.find((g) => g.name === campus.value)?.buildings || []
    : s.options.activeBuildings,
);
watch(
  () => fields.building,
  (value) => {
    if (value) campus.value = campusOf(value);
  },
);
function changeCampus() {
  fields.building = "";
  fields.room = "";
}
const files = ref([]),
  working = ref(false),
  error = ref(""),
  busy = ref(false),
  percent = ref(0),
  match = ref(null);
// getRandomValues also works when opening a QR link over a classroom LAN.
const newRequestId = () =>
  Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) =>
    b.toString(16).padStart(2, "0"),
  ).join("");
let done = false;
const requestId = newRequestId();
const code = ref(String(router.currentRoute.value.query.asset || "")),
  device = ref(null),
  looking = ref(false),
  lookupError = ref("");
const expanded = ref(
  !!code.value || router.currentRoute.value.query.lookup === "1",
);
const suggestions = computed(() => {
  if (device.value) return equipmentProjects(device.value.name);
  if (
    fields.category === "水暖" &&
    /教学楼|化学楼|物理楼|人文楼/.test(fields.building)
  )
    return ["洗手池排水缓慢", "水槽下水管漏水", "卫生间水龙头损坏"];
  return projects[fields.category] || [];
});
async function findAsset() {
  if (looking.value || busy.value) return;
  lookupError.value = "";
  const key = code.value.trim().toUpperCase();
  if (!/^[A-Z0-9][A-Z0-9-]{2,23}$/.test(key)) {
    lookupError.value = "请核对设备编号";
    return;
  }
  looking.value = true;
  try {
    const { data } = await api.get("/assets/" + key);
    device.value = data;
    Object.assign(fields, {
      building: data.building,
      room: data.room,
      category: data.category,
    });
    error.value = "";
  } catch (e) {
    lookupError.value = message(e);
  } finally {
    looking.value = false;
  }
}
function clearAsset() {
  if (device.value)
    Object.assign(fields, { building: "", room: "", category: "" });
  device.value = null;
  code.value = "";
  if (router.currentRoute.value.query.asset)
    router.replace({ path: "/my/orders/new" });
  expanded.value = false;
  lookupError.value = "";
}
function applyDraft(draft) {
  Object.assign(fields, draft);
  if (device.value) fields.category = device.value.category;
}
watch(
  () => s.pendingDraft,
  (draft) => {
    if (!draft || draft.owner !== s.user.id) return;
    const { building, room, description, category } = draft.fields;
    fields.description = description;
    if (!device.value && !code.value) {
      if (building && fields.building && building !== fields.building)
        fields.room = "";
      if (building) fields.building = building;
      if (room) fields.room = room;
      if (category) fields.category = category;
    }
    s.pendingDraft = null;
    toast("已填入草稿，请核对内容并添加照片");
  },
  { immediate: true },
);
onMounted(() => {
  if (code.value) findAsset();
});
watch(
  () => [fields.category, fields.building, fields.room.trim()],
  ([category, building, room], _, cleanup) => {
    match.value = null;
    if (!category || !building || !room) return;
    const ctrl = new AbortController();
    const timer = setTimeout(async () => {
      try {
        const { data } = await api.get("/repair_orders/duplicates", {
          params: { category, building, room },
          signal: ctrl.signal,
        });
        if (!ctrl.signal.aborted && data.found) match.value = data.id;
      } catch {
        /* This hint must never block submission. */
      }
    }, 300);
    cleanup(() => {
      clearTimeout(timer);
      ctrl.abort();
    });
  },
);
useDraftGuard(
  () =>
    !done &&
    (fields.priority !== "P2" ||
      fields.category ||
      fields.building ||
      fields.room ||
      fields.description ||
      files.value.length ||
      working.value),
  () => !done && busy.value,
  "放弃本次报修？",
);
const mobile = useMediaQuery("(max-width: 760px)");
const showMore = ref(false);
const categories = computed(() => {
  const all = s.options.activeCategories;
  if (!mobile.value || showMore.value || all.length <= 4) return all;
  const common = all.slice(0, 3);
  if (fields.category && !common.includes(fields.category))
    common[2] = fields.category;
  return common;
});
const tried = ref(false),
  summary = ref(null),
  photoError = ref("");
const issues = computed(() => {
  const problems = {};
  if (!tried.value) return problems;
  if (!device.value) {
    if (!campus.value) problems.campus = "请选择校区";
    if (!choices.value.includes(fields.building))
      problems.building = "请选择楼栋";
    if (!fields.room.trim()) problems.room = "请填写房间号或公共区域";
    if (!s.options.activeCategories.includes(fields.category))
      problems.category = "请选择故障类型";
  }
  if (fields.description.trim().length < 5)
    problems.description = "请至少填写 5 个字";
  if (!files.value.length) problems.photos = "请添加至少 1 张现场照片";
  return problems;
});
function locate(key) {
  const field = document.getElementById("report-" + key);
  const target =
    field.querySelector("button:not(:disabled), input:not(:disabled)") || field;
  target.focus({ preventScroll: true });
  field.scrollIntoView({ block: "center" });
}
let uploaded = new WeakMap();
watch(files, () => {
  photoError.value = "";
});
async function uploadPhotos() {
  for (const [index, file] of files.value.entries()) {
    if (uploaded.has(file)) continue;
    const body = new FormData();
    body.append("image", file);
    try {
      const { data } = await api.post("/repair_orders/photos", body, {
        timeout: 90000,
        onUploadProgress: (e) => {
          percent.value = Math.floor(
            (95 * (index + (e.progress || 0))) / files.value.length,
          );
        },
      });
      uploaded.set(file, data.token);
    } catch (e) {
      photoError.value = "第 " + (index + 1) + " 张上传失败，" + message(e);

      return false;
    }
  }
  return true;
}
async function submit() {
  if (busy.value || working.value || looking.value) return;
  if (!device.value && code.value.trim()) {
    lookupError.value = "请先查询设备，或取消关联";
    document.querySelector(".lookupLine input")?.focus();
    return;
  }
  error.value = "";
  tried.value = true;
  if (Object.keys(issues.value).length) {
    await nextTick();
    summary.value.focus();
    return;
  }
  photoError.value = "";
  percent.value = 0;
  busy.value = true;
  try {
    if (!(await uploadPhotos())) return;
    const body = new FormData();
    for (const [k, v] of Object.entries({
      ...fields,
      requestId,
    }))
      body.append(k, v);
    if (device.value) body.append("assetCode", device.value.code);
    files.value.forEach((file) =>
      body.append("photoToken", uploaded.get(file)),
    );
    const { data } = await api.post("/repair_orders", body, {
      timeout: 90000,
      onUploadProgress: (e) => {
        percent.value = Math.round((e.progress || 0) * 100);
      },
    });
    done = true;
    await router.replace("/my/orders/" + data.id);
    toast("报修提交成功");
  } catch (e) {
    if (e.response?.status === 410) {
      uploaded = new WeakMap();
      photoError.value = message(e);
    } else error.value = message(e);
  } finally {
    busy.value = false;
    if (photoError.value) {
      await nextTick();
      locate("photos");
    }
  }
}
</script>
<template>
  <main class="editor">
    <div class="reportHeading">
      <RouterLink to="/my/orders" class="back" aria-label="返回我的报修"
        ><ArrowLeft /><span>我的报修</span></RouterLink
      >
      <h1>提交报修</h1>
      <button aria-label="报修助手" type="button" @click="openAssistant()">
        <MessagesSquare />
      </button>
    </div>
    <form @submit.prevent="submit" novalidate :aria-busy="busy" :inert="busy">
      <div
        v-if="Object.keys(issues).length"
        ref="summary"
        class="errorSummary"
        tabindex="-1"
        role="alert"
      >
        <strong>请检查以下内容</strong>
        <a
          v-for="(text, key) in issues"
          :key="key"
          :href="'#report-' + key"
          @click.prevent="locate(key)"
          >{{ text }}</a
        >
      </div>
      <div class="assetLookup">
        <span v-if="!device && !expanded" class="requiredHint"
          ><i aria-hidden="true">*</i> 为必填项</span
        >
        <template v-if="device">
          <ScanLine />
          <div>
            <strong>{{ device.name }} · {{ device.code }}</strong>
            <p>{{ device.building }} / {{ device.room }}　已带入位置和类型</p>
          </div>
          <button type="button" :disabled="busy" @click="clearAsset">
            取消关联
          </button>
        </template>
        <template v-else-if="expanded">
          <div class="lookupLine">
            <Input
              v-model="code"
              aria-label="设备编号"
              maxlength="24"
              placeholder="例如 WT-005"
              :disabled="looking"
              @keydown.enter.prevent="findAsset"
            />
            <button type="button" @click="findAsset" :disabled="looking">
              查询设备
            </button>
            <button type="button" @click="clearAsset" :disabled="looking">
              取消关联
            </button>
          </div>
          <p v-if="lookupError" class="error" role="alert">{{ lookupError }}</p>
        </template>
        <button v-else type="button" @click="expanded = true">
          ＋ 关联设备编号（选填）
        </button>
      </div>
      <div v-if="device" class="assetType">
        故障类型
        <div>
          <component :is="icons[device.category] || icons.其他" />{{
            device.category
          }}<LockKeyhole />
        </div>
      </div>
      <div class="pair" v-if="!device">
        <label
          ><University />校区<i aria-hidden="true">*</i
          ><select
            id="report-campus"
            :aria-invalid="!!issues.campus"
            :aria-describedby="issues.campus ? 'err-campus' : undefined"
            aria-label="校区"
            v-model="campus"
            required
            @change="changeCampus"
          >
            <option disabled value="">选择校区</option>
            <option v-for="g in locations" :key="g.name">
              {{ g.name }}
            </option></select
          ><span id="err-campus" v-if="issues.campus" class="fieldError">{{
            issues.campus
          }}</span></label
        >
        <label
          ><MapPin />楼栋<i aria-hidden="true">*</i
          ><select
            id="report-building"
            :aria-invalid="!!issues.building"
            :aria-describedby="issues.building ? 'err-building' : undefined"
            aria-label="楼栋"
            required
            v-model="fields.building"
            @change="fields.room = ''"
          >
            <LocationOptions :buildings="choices" /></select
          ><span id="err-building" v-if="issues.building" class="fieldError">{{
            issues.building
          }}</span></label
        >
        <label
          ><DoorClosed />房间号或公共区域<i aria-hidden="true">*</i
          ><Input
            id="report-room"
            :aria-invalid="!!issues.room"
            :aria-describedby="issues.room ? 'err-room' : undefined"
            required
            v-model="fields.room"
            maxlength="20"
            placeholder="如 305 或 3层东盥洗室"
          /><span id="err-room" v-if="issues.room" class="fieldError">{{
            issues.room
          }}</span></label
        >
      </div>
      <fieldset
        v-if="!device"
        id="report-category"
        :aria-invalid="!!issues.category"
        :aria-describedby="issues.category ? 'err-category' : undefined"
      >
        <legend>故障类型<i aria-hidden="true">*</i></legend>
        <div
          class="categoryRow"
          :class="{
            fold: mobile && !showMore && s.options.activeCategories.length > 4,
          }"
        >
          <ToggleGroup
            type="single"
            class="types"
            aria-label="故障类型"
            :model-value="fields.category"
            @update:model-value="
              (v) => {
                if (v) fields.category = v;
              }
            "
            ><ToggleGroupItem
              :value="v"
              v-for="(v, i) in categories"
              :key="v"
              variant="outline"
              ><component
                :is="icons[v] || icons.其他"
                :style="{
                  color: [
                    '#1775aa',
                    '#bf610f',
                    '#8259ad',
                    '#ad4057',
                    '#148072',
                  ][i % 5],
                }" />{{ v
              }}<Check v-if="v === fields.category" /></ToggleGroupItem
          ></ToggleGroup>
          <button
            v-if="mobile && s.options.activeCategories.length > 4"
            class="moreTypes"
            type="button"
            :aria-expanded="showMore"
            @click="showMore = !showMore"
          >
            {{ showMore ? "收起" : "更多"
            }}<span aria-hidden="true">{{ showMore ? "−" : "+" }}</span>
          </button>
        </div>
        <span id="err-category" v-if="issues.category" class="fieldError">{{
          issues.category
        }}</span>
      </fieldset>
      <fieldset class="urgency">
        <legend>紧急程度<i aria-hidden="true">*</i></legend>
        <select v-model="fields.priority" aria-label="紧急程度">
          <option
            v-for="r in s.options.rules"
            :key="r.priority"
            :value="r.priority"
          >
            {{ priorities[r.priority] }} · {{ responseTime(r) }}内接单
          </option>
        </select>
        <div class="priorityChoices">
          <button
            v-for="r in [...s.options.rules].sort((a, b) =>
              b.priority.localeCompare(a.priority),
            )"
            type="button"
            :key="r.priority"
            :aria-pressed="fields.priority === r.priority"
            :class="r.priority"
            @click="fields.priority = r.priority"
          >
            {{ priorities[r.priority] }}
          </button>
        </div>
      </fieldset>
      <div
        class="projectChoices"
        v-if="suggestions.length && !fields.description.trim()"
      >
        <span>常见维修项目</span>
        <button
          v-for="project in suggestions"
          type="button"
          :key="project"
          @click="fields.description = project"
        >
          {{ project }}
        </button>
      </div>
      <label
        ><FileText />问题描述<i aria-hidden="true">*</i
        ><small>{{ fields.description.length }} / 500</small
        ><Textarea
          id="report-description"
          :aria-invalid="!!issues.description"
          :aria-describedby="issues.description ? 'err-description' : undefined"
          rows="3"
          v-model="fields.description"
          minlength="5"
          maxlength="500"
          :placeholder="
            device
              ? '请描述' + device.name + '的故障现象和影响范围'
              : '请描述故障位置和具体情况，至少 5 个字'
          "
          required
        /><span
          id="err-description"
          v-if="issues.description"
          class="fieldError"
          >{{ issues.description }}</span
        ></label
      >
      <p v-if="match" role="status" class="duplicate">
        你在这里已有同类型工单正在处理。<RouterLink :to="'/my/orders/' + match"
          >查看已有工单</RouterLink
        >，不同问题可继续提交。
      </p>
      <div
        id="report-photos"
        role="group"
        aria-labelledby="photo-heading"
        :aria-invalid="!!issues.photos || !!photoError"
      >
        <div id="photo-heading" class="photoHeading">
          现场照片<i aria-hidden="true">*</i
          ><small>1–5 张 JPG / PNG，每张 ≤ 5 MiB</small>
        </div>
        <span v-if="issues.photos" class="fieldError">{{ issues.photos }}</span>
        <p v-if="photoError" class="fieldError" role="alert">
          {{ photoError }}
          <button type="button" class="retry" @click="submit">重试上传</button>
        </p>
        <PhotoPicker
          v-model="files"
          v-model:working="working"
          :disabled="busy"
        />
      </div>
      <DraftAssistant
        :photo="files[0]"
        :fields="fields"
        :disabled="busy || working"
        @apply="applyDraft"
      />
      <progress
        v-if="busy"
        max="100"
        :value="percent"
        aria-label="图片上传进度"
      ></progress>
      <small>请避开人脸、证件等隐私信息。派单前可撤回。</small>
      <p class="error" role="alert" v-if="error">{{ error }}</p>
      <Button
        type="submit"
        class="primary"
        :disabled="busy || working || looking"
        ><LoaderCircle v-if="busy" class="spin" /><Send v-else />{{
          busy ? "提交中 " + percent + "%" : "提交工单"
        }}</Button
      >
    </form>
  </main>
</template>
<style scoped>
.editor .pair {
  grid-template-columns: 0.85fr 1.32fr 1.28fr;
  gap: 12px;
}
.editor .pair label {
  min-width: 0;
}
.editor .types {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
.editor .types button {
  padding-inline: 10px;
  gap: 6px;
  font-size: 14px;
  min-height: 46px;
}
.editor .types svg:first-child {
  width: 19px;
  height: 19px;
}
.projectChoices {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  color: var(--muted-foreground);
  font-size: 13px;
}
.projectChoices button {
  padding: 5px 9px;
  border: 1px solid var(--rule);
  border-radius: 6px;
  color: var(--pine);
  background: var(--card);
}
.projectChoices button:hover {
  background: var(--accent);
}
@media (max-width: 620px) {
  .editor .pair {
    grid-template-columns: minmax(0, 0.82fr) minmax(0, 1.18fr);
  }
  .editor .pair label:last-child {
    grid-column: 1/-1;
  }

  .projectChoices span {
    width: 100%;
  }
}

.reportHeading button {
  display: none;
}
@media (max-width: 760px) {
  .reportHeading {
    display: flex;
    align-items: center;
    justify-content: space-between;
    min-height: 56px;
    border-bottom: 1px solid var(--rule);
    margin: 0 -20px 18px;
    padding: 0 20px;
  }
  .editor .reportHeading h1 {
    font-size: 17px;
    margin: 0;
  }
  .reportHeading button {
    display: flex;
    width: 36px;
    height: 44px;
  }
  .editor .reportHeading .back {
    width: 36px;
    margin: 0;
  }
  .back span {
    display: none;
  }
  .editor .draftAid {
    background: var(--accent);
    border-radius: 8px;
    padding: 8px 12px;
    border: none;
  }
  .editor form > .primary {
    position: sticky;
    bottom: 10px;
    z-index: 3;
    box-shadow: 0 12px 0 8px var(--background);
  }
  .editor form > .primary:disabled {
    opacity: 1;
    filter: saturate(0.45);
  }
}
.assetLookup {
  font-size: 14px;
  color: var(--muted-foreground);
}
.assetLookup button {
  color: var(--pine);
  white-space: nowrap;
  font-size: 13px;
}
.assetLookup:has(strong) {
  display: flex;
  align-items: center;
  gap: 11px;
  background: var(--sidebar);
  border-radius: 10px;
  padding: 14px;
  font-size: 13px;
}
.assetLookup svg {
  color: var(--pine);
  width: 23px;
  height: 23px;
}
.assetLookup button {
  margin-left: auto;
}
.assetLookup p {
  margin-top: 3px;
  font-size: 12px;
}
.assetType,
.urgency legend {
  font-weight: 600;
}
.assetType div {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 12px;
  border: 1px solid var(--rule);
  border-radius: 8px;
  margin-top: 8px;
  font-weight: 400;
}
.assetType svg:last-child {
  margin-left: auto;
  color: var(--muted-foreground);
}
.urgency {
  position: relative;
}
.urgency select {
  position: absolute;
  right: 0;
  top: -24px;
  text-align: right;
  padding: 0 4px;
  width: auto;
  color: var(--muted-foreground);
  font-size: 12px;
  height: 24px;
  background: transparent;
  border: none;
  margin: 0;
}
.priorityChoices {
  display: flex;
  gap: 8px;
  margin-top: 10px;
}
.priorityChoices button {
  flex: 1;
  border: 1px solid var(--input);
  border-radius: 7px;
  min-height: 44px;
}
.priorityChoices button[aria-pressed="true"] {
  color: var(--pine);
  background: var(--accent);
  border-color: var(--pine);
}
.priorityChoices .P0[aria-pressed="true"] {
  color: var(--destructive);
  background: color-mix(in srgb, var(--destructive) 7%, var(--card));
  border-color: var(--destructive);
}
@media (max-width: 760px) {
  .editor form {
    gap: 18px;
  }
  .editor .primary {
    min-height: 46px;
  }
  .editor .types button {
    min-height: 45px;
    font-size: 14px;
  }
  .editor .assetLookup:has(strong) {
    padding: 13px;
  }
}
.assetLookup strong {
  color: var(--foreground);
  overflow-wrap: anywhere;
}
.lookupLine {
  display: flex;
  align-items: center;
  gap: 10px;
}
.lookupLine input {
  min-width: 0;
}

.types button {
  white-space: normal;
  overflow-wrap: anywhere;
  height: auto;
}
.duplicate {
  font-size: 14px;
  background: var(--accent);
  padding: 12px;
  border-radius: 8px;
}
.duplicate a {
  color: var(--pine);
  text-decoration: underline;
}
progress {
  width: 100%;
  accent-color: var(--pine);
}

.editor i,
.fieldError,
.errorSummary {
  color: var(--destructive);
}
.editor i {
  font-style: normal;
  margin-left: 3px;
}
.requiredHint {
  font-size: 12px;
  color: var(--muted-foreground);
  float: right;
  pointer-events: none;
}

.fieldError {
  display: block;
  margin-top: 5px;
  font-size: 13px;
  font-weight: 500;
}
.errorSummary {
  padding: 10px 14px;
  border-left: 3px solid currentColor;
}
.errorSummary a,
.retry {
  display: block;
  text-decoration: underline;
  text-underline-offset: 3px;
  font-size: 14px;
  line-height: 1.9;
}
.editor [aria-invalid="true"]:is(select, input, textarea) {
  border-color: var(--destructive);
}
.photoHeading {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  font-weight: 600;
}
.photoHeading small {
  margin-left: auto;
  font-size: 12px;
  font-weight: 400;
  color: var(--muted-foreground);
}
.moreTypes {
  font-size: 14px;
  color: var(--pine);
  min-height: 42px;
  gap: 3px;
}
@media (max-width: 760px) {
  .editor form {
    gap: 14px;
  }
  .editor .pair {
    gap: 8px 10px;
  }
  .editor .pair :is(input, select) {
    height: 42px;
    line-height: 22px;
    padding-block: 7px;
    margin-top: 5px;
    text-overflow: ellipsis;
  }
  .editor .categoryRow {
    display: grid;
    margin-top: 6px;
  }
  .editor .categoryRow.fold {
    grid-template-columns: minmax(0, 3fr) minmax(0, 1fr);
    gap: 6px;
  }
  .editor .categoryRow .types {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 6px;
    margin: 0;
  }
  .editor .fold .types {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .editor .categoryRow :deep(button) {
    padding: 0 2px;
    justify-content: center;
    min-height: 42px;
    gap: 4px;
    border: 1px solid var(--input);
    border-radius: 7px;
    font-size: 14px;
    white-space: nowrap;
  }
  .editor .categoryRow :deep(svg) {
    width: 16px;
    height: 16px;
    margin: 0;
  }
  .editor .categoryRow :deep(button[data-state="on"] svg:first-child) {
    display: none;
  }
  .editor .categoryRow :deep(button[data-state="on"]) {
    color: var(--pine);
    border-color: var(--pine);
  }
  .editor :deep(textarea) {
    height: 78px;
    min-height: 76px;
  }
  .editor .pair :deep(input) {
    height: 42px;
    min-height: 0;
    padding-block: 7px;
    margin-top: 5px;
  }
  .editor :deep(.picker .upload) {
    min-height: 56px;
  }
  .editor .priorityChoices {
    margin-top: 6px;
  }
  .editor .priorityChoices button {
    min-height: 40px;
  }
  .editor .projectChoices {
    flex-wrap: nowrap;
    overflow-x: auto;
    white-space: nowrap;
    padding-bottom: 2px;
  }
  .editor .projectChoices span {
    display: none;
  }
  .editor form {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 365px) {
  .editor .categoryRow :deep(button:not([data-state="on"]) svg) {
    display: none;
  }
  .photoHeading small {
    font-size: 11px;
  }
}
</style>
