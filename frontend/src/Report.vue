<script setup>
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Input } from "@/components/ui/input";
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";
import { ref, watch, reactive } from "vue";
import PhotoPicker from "./PhotoPicker.vue";
import DraftAssistant from "./DraftAssistant.vue";
import { useRouter } from "vue-router";
import { useDraftGuard } from "./useDraftGuard";
import {
  ArrowLeft,
  Check,
  MapPin,
  DoorClosed,
  FileText,
  ImagePlus,
  Send,
  LoaderCircle,
} from "lucide-vue-next";
import { api, icons, message, useSession, toast } from "./shared";
const s = useSession(),
  router = useRouter();
const fields = reactive({
  priority: "P2",
  category: "",
  building: "",
  room: "",
  description: "",
});
const files = ref([]),
  working = ref(false),
  error = ref(""),
  busy = ref(false),
  percent = ref(0),
  match = ref(null);
let done = false,
  requestId = crypto.randomUUID();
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
async function submit() {
  if (
    !fields.category ||
    !files.value.length ||
    fields.description.trim().length < 5 ||
    !fields.room.trim()
  ) {
    error.value = "请选择类型，填好位置和至少 5 字描述，并上传至少一张照片。";
    return;
  }
  if (busy.value || working.value) return;
  percent.value = 0;
  busy.value = true;
  const body = new FormData();
  for (const [k, v] of Object.entries({
    ...fields,
    requestId,
  }))
    body.append(k, v);
  files.value.forEach((file) => body.append("image", file));
  try {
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
    error.value = message(e);
    if (e.response?.status === 409) requestId = crypto.randomUUID();
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <main class="editor">
    <RouterLink to="/my/orders" class="back"><ArrowLeft />我的报修</RouterLink>
    <h1>提交报修</h1>
    <form @submit.prevent="submit">
      <fieldset>
        <legend>故障类型</legend>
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
            v-for="(v, i) in s.options.categories"
            :key="v"
            variant="outline"
            ><component
              :is="icons[v]"
              :style="{
                color: ['#1775aa', '#bf610f', '#8259ad', '#ad4057', '#148072'][
                  i
                ],
              }" />{{ v
            }}<Check v-if="v === fields.category" /></ToggleGroupItem
        ></ToggleGroup>
      </fieldset>
      <div class="pair">
        <label
          ><MapPin />楼栋<select required v-model="fields.building">
            <option disabled value="">选择楼栋</option>
            <option v-for="b in s.options.buildings" :key="b">{{ b }}</option>
          </select></label
        >
        <label
          ><DoorClosed />房间号<Input
            required
            v-model="fields.room"
            maxlength="20"
            placeholder="如 402"
        /></label>
      </div>
      <label
        ><FileText />问题描述<small>{{ fields.description.length }} / 500</small
        ><Textarea
          rows="3"
          v-model="fields.description"
          minlength="5"
          maxlength="500"
          placeholder="请描述故障位置和具体情况，至少 5 个字"
          required
      /></label>
      <p v-if="match" role="status" class="duplicate">
        你在这里已有同类型工单正在处理。<RouterLink :to="'/my/orders/' + match"
          >查看已有工单</RouterLink
        >，不同问题可继续提交。
      </p>
      <label
        >紧急程度<select v-model="fields.priority" aria-label="紧急程度">
          <option value="P0">紧急 · 15 分钟内接单</option>
          <option value="P1">较高 · 2 小时内接单</option>
          <option value="P2">普通 · 24 小时内接单</option>
          <option value="P3">较低 · 48 小时内接单</option>
        </select></label
      >
      <div>
        <label
          ><ImagePlus />现场照片<small>JPG / PNG，每张 ≤ 5 MB</small></label
        >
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
        @apply="Object.assign(fields, $event)"
      />
      <progress
        v-if="busy"
        max="100"
        :value="percent"
        aria-label="图片上传进度"
      ></progress>
      <small>请避开人脸、证件等隐私信息。派单前可撤回。</small>
      <p class="error" role="alert" v-if="error">{{ error }}</p>
      <Button type="submit" class="primary" :disabled="busy || working"
        ><LoaderCircle v-if="busy" class="spin" /><Send v-else />{{
          busy ? "提交中 " + percent + "%" : "提交工单"
        }}</Button
      >
    </form>
  </main>
</template>
<style scoped>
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
</style>
