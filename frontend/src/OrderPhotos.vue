<script setup>
import { ref, computed } from "vue";
import {
  Images,
  Maximize2,
  X,
  ChevronLeft,
  ChevronRight,
} from "lucide-vue-next";
const props = defineProps({ order: Object });
const slides = computed(() =>
  ["before", "after"].flatMap((stage) =>
    Array.from(
      {
        length:
          props.order[stage + "Count"] ??
          (stage === "before" && props.order.hasImage ? 1 : 0),
      },
      (_, i) => ({
        src:
          "/api/repair_orders/" +
          props.order.id +
          "/image" +
          (stage === "before" && !i ? "" : "?stage=" + stage + "&index=" + i),
        label: (stage === "before" ? "报修现场" : "维修完成") + " " + (i + 1),
      }),
    ),
  ),
);
const opened = ref(false),
  current = ref(0),
  dialog = ref(null),
  failed = ref(false);
function select(i) {
  current.value = (i + slides.value.length) % slides.value.length;
  failed.value = false;
}
</script>
<template>
  <section v-if="slides.length">
    <h2>
      <Images />{{
        order.afterCount && order.beforeCount
          ? "维修前后对照"
          : order.afterCount
            ? "完工照片"
            : "现场照片"
      }}
    </h2>
    <p v-if="failed" role="alert" class="error">
      照片加载失败
      <button type="button" @click="failed = false">重新加载</button>
    </p>
    <button
      v-else
      type="button"
      class="photo"
      aria-label="查看原图"
      @click="
        opened = true;
        dialog.showModal();
      "
    >
      <img
        :src="slides[current].src"
        :alt="slides[current].label"
        @error="failed = true"
      /><Maximize2 />
    </button>
    <div class="strip" v-if="slides.length > 1">
      <button
        v-for="(pic, i) in slides"
        :key="pic.src"
        :aria-pressed="i === current"
        @click="select(i)"
      >
        <img :src="pic.src" alt="" loading="lazy" />{{ pic.label }}
      </button>
    </div>
    <dialog
      @close="opened = false"
      ref="dialog"
      aria-label="查看工单照片"
      @keydown.left.prevent="select(current - 1)"
      @keydown.right.prevent="select(current + 1)"
      @click.self="dialog.close()"
    >
      <button class="close" aria-label="关闭原图" @click="dialog.close()">
        <X />
      </button>
      <img
        v-if="opened"
        :src="slides[current].src"
        :alt="slides[current].label"
      />
      <footer>
        <button
          v-if="slides.length > 1"
          aria-label="上一张"
          @click="select(current - 1)"
        >
          <ChevronLeft />
        </button>
        {{ slides[current].label }}　{{ current + 1 }} / {{ slides.length }}
        <button
          v-if="slides.length > 1"
          aria-label="下一张"
          @click="select(current + 1)"
        >
          <ChevronRight />
        </button>
      </footer>
    </dialog>
  </section>
</template>
<style scoped>
.strip {
  display: flex;
  gap: 8px;
  overflow: auto;
  margin: 10px 0 0;
  padding-bottom: 4px;
}
.strip button {
  flex: 0 0 76px;
  display: grid;
  font-size: 12px;
  gap: 4px;
  padding: 3px;
  border: 1px solid transparent;
  border-radius: 6px;
}
.strip button[aria-pressed="true"] {
  border-color: var(--pine);
  color: var(--pine);
}
.strip img {
  width: 68px;
  height: 46px;
  object-fit: cover;
  border-radius: 4px;
}
dialog {
  margin: auto;
  background: #111714;
  color: white;
  max-width: 100vw;
  max-height: 100dvh;
  border-radius: 10px;
  padding: 0;
}
dialog::backdrop {
  background: #07100beb;
}
dialog img {
  max-width: 96vw;
  max-height: 84dvh;
  object-fit: contain;
}
dialog button {
  color: white;
  background: #26362f;
  border-radius: 50%;
  width: 40px;
  height: 40px;
}
dialog .close {
  position: absolute;
  top: 12px;
  right: 12px;
}
dialog footer {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 20px;
  padding: 10px;
}
</style>
