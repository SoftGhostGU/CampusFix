<script setup>
import { ref, watch } from "vue";
import { ScanLine, LoaderCircle, Check } from "lucide-vue-next";
import { api, message } from "./shared";
const props = defineProps({ photo: File, fields: Object, disabled: Boolean });
const emit = defineEmits(["apply"]);
const busy = ref(false),
  error = ref(""),
  draft = ref(null);
watch(
  () => props.photo,
  () => {
    draft.value = null;
    error.value = "";
  },
);
async function identify() {
  if (!props.photo || busy.value) return;
  const photo = props.photo;
  const body = new FormData();
  body.append("image", photo);
  body.append("description", props.fields.description);
  busy.value = true;
  error.value = "";
  draft.value = null;
  try {
    const { data } = await api.post("/ai/draft", body, { timeout: 50000 });
    if (photo === props.photo) draft.value = data;
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
function apply() {
  const { category, priority, description } = draft.value;
  emit("apply", { category, priority, description });
  draft.value = null;
}
</script>
<template>
  <section class="helper draftAid">
    <button
      type="button"
      class="assistLink"
      :disabled="busy || disabled || !photo"
      @click="identify"
    >
      <LoaderCircle v-if="busy" class="spin" /><ScanLine v-else />{{
        busy ? "正在识别现场…" : draft ? "重新识别" : "AI 识别并拟写报修单"
      }}
    </button>
    <small>{{
      photo
        ? "点击后将首图和描述发送至 ChatECNU，请避开个人信息。"
        : "添加照片后，可识别故障类型并生成描述。"
    }}</small>
    <p class="error" v-if="error" role="alert">{{ error }}</p>
    <div class="suggestion" v-if="draft" aria-live="polite">
      <strong
        >{{ draft.category }} · {{ draft.priority }}
        {{
          { P0: "紧急", P1: "较高", P2: "普通", P3: "较低" }[draft.priority]
        }}</strong
      >
      <p>{{ draft.description }}</p>
      <small v-if="draft.question">{{ draft.question }}</small>
      <div class="choices">
        <button
          type="button"
          :disabled="disabled"
          class="assistLink"
          @click="apply"
        >
          <Check />{{
            fields.description ? "替换描述、类型和紧急程度" : "填入表单"
          }}
        </button>
        <button type="button" @click="draft = null">舍弃</button>
      </div>
    </div>
  </section>
</template>
