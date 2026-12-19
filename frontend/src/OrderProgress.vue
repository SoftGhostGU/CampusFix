<script setup>
import { computed } from "vue";
import { Progress } from "@/components/ui/progress";
import { Check } from "lucide-vue-next";
const props = defineProps({ state: String });
const steps = ["已提交", "已派单", "维修中", "已完成"];
const step = computed(() =>
  ["PENDING", "ASSIGNED", "IN_PROGRESS", "COMPLETED"].indexOf(props.state),
);
</script>
<template>
  <div class="tracker" v-if="step >= 0">
    <Progress
      aria-label="报修处理阶段"
      :aria-valuetext="steps[step]"
      :model-value="(step * 100) / 3"
      class="stageLine"
    />
    <ol>
      <li
        v-for="(v, i) in steps"
        :key="v"
        :class="{ reached: i <= step, now: i === step }"
        :aria-current="i === step ? 'step' : undefined"
      >
        <span><Check v-if="i < step" /></span>{{ v }}
      </li>
    </ol>
  </div>
</template>
