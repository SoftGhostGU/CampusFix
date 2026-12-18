<script setup>
import { ref, watch } from "vue";
import { BookOpen, PenLine, LoaderCircle, ArrowUpRight } from "lucide-vue-next";
import { api, message } from "./shared";
const props = defineProps({
  order: Object,
  report: Boolean,
  notes: String,
  disabled: Boolean,
});
const emit = defineEmits(["apply"]);
const busy = ref(false),
  output = ref(null),
  error = ref(""),
  photo = ref(false),
  expanded = ref(false);
watch(
  () => [props.notes, photo.value],
  () => {
    output.value = null;
    error.value = "";
  },
);
async function ask() {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  output.value = null;
  const notes = props.notes,
    withPhoto = photo.value;
  try {
    const { data } = await api.post(
      "/ai/admin/orders/" +
        props.order.id +
        (props.report ? "/report" : "/advice"),
      { notes, withPhoto },
      { timeout: 110000 },
    );
    if (notes === props.notes && withPhoto === photo.value) output.value = data;
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="helper" :class="report ? 'reportAid' : 'repairAid'">
    <template v-if="report">
      <button
        class="assistLink"
        type="button"
        :disabled="disabled || busy || notes.trim().length < 3"
        @click="ask"
        title="输入实际处理情况后，发送记录至 ChatECNU 整理"
      >
        <LoaderCircle v-if="busy" class="spin" /><PenLine v-else />{{
          busy ? "正在整理…" : "AI 整理维修记录"
        }}
      </button>
      <div class="suggestion" v-if="output">
        <p>{{ output.report }}</p>
        <div class="choices">
          <button
            type="button"
            class="assistLink"
            :disabled="disabled"
            @click="
              emit('apply', output.report);
              output = null;
            "
          >
            采用这份记录
          </button>
          <button type="button" @click="output = null">舍弃</button>
        </div>
      </div>
    </template>
    <template v-else>
      <button
        class="assistLink"
        :aria-expanded="expanded"
        type="button"
        @click="expanded = !expanded"
      >
        <BookOpen />AI 维修建议<span>{{ expanded ? "收起" : "查看" }}</span>
      </button>
      <div v-if="expanded" class="suggestion">
        <small>将工单描述与同类完工记录发送给 ChatECNU，供现场核查参考。</small>
        <label v-if="order.beforeCount" class="matchPhoto"
          ><input
            type="checkbox"
            v-model="photo"
            :disabled="busy"
          />同时比对本单首图和最多 4 张历史首图</label
        >
        <button type="button" class="assistLink" :disabled="busy" @click="ask">
          <LoaderCircle v-if="busy" class="spin" />{{
            busy ? "正在查找相似案例…" : output ? "重新分析" : "查找案例并分析"
          }}
        </button>
        <template v-if="output">
          <p>
            {{ output.advice || "模型暂未给出建议，请参考以下现场核对要点。" }}
          </p>
          <strong>现场核对要点</strong>
          <p>{{ output.guide }}</p>
          <small>{{ output.method }}</small>
          <a
            v-for="c in output.sources"
            :key="c.id"
            class="reference"
            :href="'/admin/orders/' + c.id"
            target="_blank"
            rel="noopener"
          >
            <strong>{{ c.number }} <ArrowUpRight :size="14" /></strong
            >{{ c.fault }}<small>{{ c.solution }}</small></a
          >
        </template>
      </div>
    </template>
    <p role="alert" class="error" v-if="error">{{ error }}</p>
  </div>
</template>
