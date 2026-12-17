<script setup>
import { ref, onBeforeUnmount } from "vue";
import { Camera, ChevronLeft, ChevronRight, X } from "lucide-vue-next";
const props = defineProps({ compact: Boolean, disabled: Boolean });
const files = defineModel({ required: true });
const working = defineModel("working", { default: false });
const error = ref(""),
  previews = ref([]),
  dragging = ref(-1);
let disposed = false;
onBeforeUnmount(() => {
  disposed = true;
  previews.value.forEach((url) => URL.revokeObjectURL(url));
});

async function resize(file) {
  if (file.size < 1024 * 1024 || !window.createImageBitmap) return file;
  const img = await createImageBitmap(file);
  try {
    if (img.width * img.height > 25000000)
      throw Error("图片像素过高，请缩小后重试");
    const scale = Math.min(1, 1920 / Math.max(img.width, img.height));
    const canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(img.width * scale));
    canvas.height = Math.max(1, Math.round(img.height * scale));
    canvas.getContext("2d").drawImage(img, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise((resolve) =>
      canvas.toBlob(resolve, file.type, 0.85),
    );
    return blob && blob.size < file.size
      ? new File([blob], file.name, { type: file.type })
      : file;
  } finally {
    img.close();
  }
}
async function add(event) {
  const selected = Array.from(event.target.files);
  event.target.value = "";
  if (!selected.length || working.value || props.disabled) return;
  error.value = "";
  if (files.value.length + selected.length > 5) {
    error.value = "最多上传 5 张照片";
    return;
  }
  if (
    selected.some(
      (f) =>
        !["image/jpeg", "image/png"].includes(f.type) ||
        !f.size ||
        f.size > 5242880,
    )
  ) {
    error.value = "请上传 JPG 或 PNG，每张不超过 5 MB";
    return;
  }
  working.value = true;
  try {
    const processed = [];
    for (const file of selected) processed.push(await resize(file));
    if (disposed) return;
    previews.value.push(...processed.map((file) => URL.createObjectURL(file)));
    files.value = [...files.value, ...processed];
  } catch {
    error.value = "图片无法处理，请缩小或更换照片";
  } finally {
    working.value = false;
  }
}
function move(i, j) {
  if (
    i < 0 ||
    j < 0 ||
    i === j ||
    j >= files.value.length ||
    working.value ||
    props.disabled
  )
    return;
  const next = [...files.value];
  next.splice(j, 0, ...next.splice(i, 1));
  previews.value.splice(j, 0, ...previews.value.splice(i, 1));
  files.value = next;
}
function remove(i) {
  URL.revokeObjectURL(previews.value.splice(i, 1)[0]);
  files.value = files.value.filter((_, n) => n !== i);
  error.value = "";
}
</script>
<template>
  <div class="picker" :class="{ compact }">
    <div v-if="files.length" class="thumbs">
      <div
        v-for="(src, i) in previews"
        :key="src"
        draggable="true"
        @dragstart="dragging = i"
        @dragend="dragging = -1"
        @dragover.prevent
        @drop.prevent="move(dragging, i)"
      >
        <img :src="src" :alt="'照片 ' + (i + 1)" draggable="false" />
        <div>
          <button
            type="button"
            :disabled="!i || disabled || working"
            :aria-label="'前移照片 ' + (i + 1)"
            @click="move(i, i - 1)"
          >
            <ChevronLeft />
          </button>
          <button
            type="button"
            :disabled="disabled || working"
            :aria-label="'删除照片 ' + (i + 1)"
            @click="remove(i)"
          >
            <X />
          </button>
          <button
            type="button"
            :disabled="i === files.length - 1 || disabled || working"
            :aria-label="'后移照片 ' + (i + 1)"
            @click="move(i, i + 1)"
          >
            <ChevronRight />
          </button>
        </div>
      </div>
    </div>
    <label class="upload" v-if="files.length < 5"
      ><Camera />{{
        working
          ? "正在处理照片…"
          : compact
            ? "添加完工照片（选填）"
            : files.length
              ? "继续添加照片"
              : "拍照或上传照片"
      }}
      · {{ files.length }}/5
      <input
        type="file"
        multiple
        accept="image/jpeg,image/png"
        :disabled="disabled || working"
        @change="add"
      />
    </label>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
  </div>
</template>
<style scoped>
.thumbs {
  display: flex;
  flex-wrap: wrap;
  gap: 9px;
  margin-top: 8px;
}
.thumbs > div {
  cursor: grab;
  background: var(--paper);
  border: 1px solid var(--rule);
  border-radius: 7px;
  overflow: hidden;
}
.thumbs img {
  width: 96px;
  height: 66px;
  object-fit: cover;
}
.thumbs button {
  padding: 7px;
  width: 32px;
}
.thumbs svg,
.upload svg {
  width: 16px;
  height: 16px;
}
.compact .upload,
.thumbs + .upload {
  min-height: 36px;
  font-size: 13px;
  display: flex;
  gap: 6px;
}
</style>
