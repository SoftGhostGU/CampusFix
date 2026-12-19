<script setup>
import { computed, ref } from "vue";
const props = defineProps({ daily: { type: Array, required: true } });
const max = computed(() =>
  Math.max(1, ...props.daily.flatMap((d) => [d.n, d.prior])),
);
const tick = computed(() => Math.ceil(max.value / 3));
const series = computed(() =>
  props.daily.map((d, k) => ({
    ...d,
    x:
      props.daily.length === 1
        ? 312
        : 34 + (556 * k) / (props.daily.length - 1),
    y: 179 - (d.n * 54) / tick.value,
    prev: 179 - (d.prior * 54) / tick.value,
  })),
);
function path(key) {
  return series.value
    .map((d, k) => {
      if (!k) return "M" + d.x + " " + d[key];
      const prev = series.value[k - 1],
        mid = (prev.x + d.x) / 2;
      return (
        "C" +
        mid +
        " " +
        prev[key] +
        " " +
        mid +
        " " +
        d[key] +
        " " +
        d.x +
        " " +
        d[key]
      );
    })
    .join(" ");
}
const active = ref(null);
const focus = computed(() => series.value[active.value]);
function track(e) {
  const box = e.currentTarget.getBoundingClientRect();
  active.value = Math.max(
    0,
    Math.min(
      props.daily.length - 1,
      Math.round(
        ((((e.clientX - box.left) / box.width) * 624 - 34) / 556) *
          (props.daily.length - 1),
      ),
    ),
  );
}
</script>
<template>
  <div
    class="plot"
    tabindex="0"
    role="group"
    aria-label="每日提交量，使用左右方向键查看每日数据"
    @pointermove="track"
    @pointerleave="active = null"
    @blur="active = null"
    @keydown.right.prevent="
      active = Math.min((active ?? -1) + 1, daily.length - 1)
    "
    @keydown.left.prevent="active = Math.max(0, (active ?? daily.length) - 1)"
  >
    <svg viewBox="0 0 624 210" preserveAspectRatio="none" aria-hidden="true">
      <defs>
        <linearGradient id="trendFill" x2="0" y2="1">
          <stop stop-color="#63bd96" stop-opacity=".4" />
          <stop offset="1" stop-color="#bbf3d8" stop-opacity="0.04" />
        </linearGradient>
      </defs>
      <path
        v-for="level in [0, 1, 2, 3]"
        :key="level"
        :d="'M30 ' + (179 - level * 54) + 'H606'"
        stroke="var(--rule)"
        stroke-dasharray="4 3"
      />
      <path
        :d="path('y') + ' L' + series.at(-1).x + ' 179 H' + series[0].x + 'Z'"
        fill="url(#trendFill)"
      />
      <path
        :d="path('prev')"
        fill="none"
        stroke="#97aec0"
        stroke-width="2"
        stroke-dasharray="5 4"
      />
      <path
        :d="path('y')"
        stroke="var(--pine)"
        fill="none"
        stroke-width="2.5"
        stroke-linejoin="round"
      />
      <template v-if="daily.length <= 31">
        <g v-for="d in series" :key="d.d">
          <circle
            v-if="daily.length === 1"
            :cx="d.x"
            :cy="d.prev"
            r="4"
            fill="#97aec0"
          />
          <circle
            :cx="d.x"
            :cy="d.y"
            r="3.6"
            stroke="var(--pine)"
            stroke-width="2"
            fill="var(--card)"
          />
        </g>
      </template>
      <path
        v-if="focus"
        :d="'M' + focus.x + ' 10V179'"
        stroke="var(--muted-foreground)"
        stroke-dasharray="2 4"
      />
    </svg>
    <span
      v-for="l in [0, 1, 2, 3]"
      :key="l"
      :style="{ top: (179 - l * 54) / 2.1 + '%' }"
      >{{ l * tick }}</span
    >
    <template v-for="(d, k) in series" :key="d.d">
      <small
        v-if="k % Math.ceil(daily.length / 7) === 0"
        :style="{ left: d.x / 6.24 + '%' }"
        >{{ d.d.slice(5).replace("-", "/") }}</small
      >
    </template>
    <div
      v-if="focus"
      class="readout"
      aria-live="polite"
      :style="{ left: 'clamp(70px,' + focus.x / 6.24 + '%,100% - 70px)' }"
    >
      {{ focus.d }}　{{ focus.n }} 单<br />{{ focus.previousDate }}　{{
        focus.prior
      }}
      单
    </div>
  </div>
</template>
<style scoped>
.plot {
  position: relative;
  height: 214px;
  margin-top: 12px;
  cursor: crosshair;
  font-size: 12px;
  color: var(--muted-foreground);
}
.plot svg {
  width: 100%;
  height: 100%;
}
.plot span,
.plot small,
.readout {
  position: absolute;
}
.plot span {
  left: 0;
  transform: translateY(-50%);
}
.plot small {
  bottom: 0;
  transform: translateX(-50%);
  font-size: 12px;
  white-space: nowrap;
}
.readout {
  background: var(--card);
  border: 1px solid var(--rule);
  box-shadow: 0 4px 16px #0001;
  color: var(--foreground);
  padding: 9px 12px;
  border-radius: 8px;
  top: 12%;
  white-space: nowrap;
  transform: translateX(-50%);
  pointer-events: none;
}
@media (max-width: 620px) {
  .plot small {
    font-size: 10px;
  }
  .plot {
    height: 180px;
  }
}
</style>
