<script setup>
import { stamp, title, useSession } from "./shared";
import Status from "./Status.vue";
const session = useSession();
defineProps({
  orders: { type: Array, required: true },
  query: Object,
  label: { type: String, required: true },
  empty: { type: String, required: true },
  waiting: Boolean,
});
function duration(minutes) {
  if (minutes < 60) return minutes + " 分钟";
  if (minutes < 1440) return Math.floor(minutes / 60) + " 小时";
  return (
    Math.floor(minutes / 1440) +
    " 天 " +
    Math.floor((minutes % 1440) / 60) +
    " 时"
  );
}
</script>

<template>
  <table class="compact summaryTable" :aria-label="label">
    <thead>
      <tr>
        <th scope="col">故障描述</th>
        <th scope="col" class="location">报修位置</th>
        <th scope="col">提交时间</th>
        <th scope="col">{{ waiting ? "已等待" : "状态" }}</th>
      </tr>
    </thead>
    <tbody>
      <tr v-for="order in orders" :key="order.id">
        <th scope="row">
          <RouterLink
            :to="{ path: session.home + '/' + order.id, query }"
            :title="order.description"
            >{{ title(order) }}</RouterLink
          >
        </th>
        <td class="location" :title="order.building + ' · ' + order.room">
          {{ order.building }}<small>{{ order.room }}</small>
        </td>
        <td>
          <time :datetime="order.created_time">{{
            stamp(order.created_time)
          }}</time>
        </td>
        <td v-if="waiting">{{ duration(order.waitingMinutes) }}</td>
        <td v-else><Status :state="order.status" /></td>
      </tr>
      <tr v-if="!orders.length">
        <td colspan="4">{{ empty }}</td>
      </tr>
    </tbody>
  </table>
</template>

<style scoped>
.summaryTable {
  table-layout: fixed;
}
.summaryTable th:first-child {
  width: auto;
}
.summaryTable th:nth-child(2) {
  width: 27%;
}
.summaryTable th:nth-child(3) {
  width: 120px;
}
.summaryTable th:last-child {
  width: 106px;
}
.summaryTable tbody th a {
  display: block;
}
.summaryTable tbody th a,
.summaryTable .location {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.summaryTable tbody .location {
  white-space: normal;
  overflow-wrap: anywhere;
}
.summaryTable .location small {
  display: block;
  color: var(--muted-foreground);
}
.summaryTable time {
  font-size: 12px;
  color: var(--muted-foreground);
}
@media (max-width: 600px) {
  .summaryTable .location {
    display: none;
  }
  .summaryTable th:nth-child(3) {
    width: 90px;
  }
  .summaryTable th:last-child {
    width: 88px;
  }
}
</style>
