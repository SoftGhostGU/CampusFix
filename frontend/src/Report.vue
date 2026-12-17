<script setup>
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Input } from "@/components/ui/input";
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";
import { ref, onUnmounted, reactive } from "vue";
import { useRouter } from "vue-router";
import { useDraftGuard } from "./useDraftGuard";
import {
  Camera,
  ArrowLeft,
  Check,
  X,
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
  category: "",
  building: "",
  room: "",
  description: "",
});
const file = ref(null),
  preview = ref(""),
  error = ref(""),
  busy = ref(false);
let done = false,
  requestId = crypto.randomUUID();
function photo(event) {
  const selected = event.target.files[0];
  if (!selected) return;
  event.target.value = "";
  if (
    !["image/png", "image/jpeg"].includes(selected.type) ||
    selected.size > 5242880
  ) {
    error.value = "请选择不超过 5 MB 的 JPG 或 PNG 图片";
    return;
  }
  clear();
  file.value = selected;
  preview.value = URL.createObjectURL(selected);
  error.value = "";
}
function clear() {
  if (preview.value) URL.revokeObjectURL(preview.value);
  preview.value = "";
  file.value = null;
}
onUnmounted(clear);
useDraftGuard(
  () => !done && (Object.values(fields).some(Boolean) || Boolean(file.value)),
  () => !done && busy.value,
  "放弃本次报修？",
);
async function submit() {
  if (
    !fields.category ||
    !file.value ||
    fields.description.trim().length < 5 ||
    !fields.room.trim()
  ) {
    error.value = "请选择类型，填好位置和至少 5 字描述，并上传一张照片。";
    return;
  }
  if (busy.value) return;
  busy.value = true;
  const body = new FormData();
  for (const [k, v] of Object.entries({
    ...fields,
    requestId,
    image: file.value,
  }))
    body.append(k, v);
  try {
    const { data } = await api.post("/repair_orders", body);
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
      <div>
        <label><ImagePlus />现场照片<small>JPG / PNG，最大 5 MB</small></label>
        <div v-if="file" class="attachment">
          <span><Check />已添加照片</span
          ><img :src="preview" alt="预览" /><button
            type="button"
            aria-label="删除照片"
            @click="clear"
          >
            <X />
          </button>
        </div>
        <label v-else class="upload"
          ><Camera />拍照或上传照片<input
            type="file"
            accept="image/jpeg,image/png"
            @change="photo"
        /></label>
      </div>
      <small>请避开人脸、证件等隐私信息。派单前可撤回。</small>
      <p class="error" role="alert" v-if="error">{{ error }}</p>
      <Button type="submit" class="primary" :disabled="busy"
        ><LoaderCircle v-if="busy" class="spin" /><Send v-else />{{
          busy ? "提交中…" : "提交工单"
        }}</Button
      >
    </form>
  </main>
</template>
