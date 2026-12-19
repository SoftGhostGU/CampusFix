<script setup>
import { ref, computed, onMounted, onUnmounted } from "vue";
import { Bell, Moon, Sun } from "lucide-vue-next";
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover";
import { api, stamp, title, toast, useSession } from "./shared";
import { refreshOrders } from "./live";

const s = useSession(),
  open = ref(false),
  items = ref([]),
  failed = ref(false);
const key = "campusfix:read:" + s.user.id;
const seen = ref(0),
  saving = ref(false);
const count = computed(
  () => items.value.filter((i) => i.id > seen.value).length,
);
const dark = ref(document.documentElement.dataset.theme === "dark");
function toggle() {
  dark.value = !dark.value;
  localStorage.setItem(
    "campusfix:theme",
    (document.documentElement.dataset.theme = dark.value ? "dark" : "light"),
  );
}
const actions = {
  create: "收到新报修",
  assign: "已派单",
  return: "请补充报修信息",
  resubmit: "已补充报修信息",
  reassign: "已改派处理人",
  rework: "收到返修申请",
  accept: "已接单",
  complete: "已完工",
  review: "收到评价",
  cancel: "已撤回",
  response_soon: "即将超出接单时限",
  response_overdue: "接单已超时",
  repair_soon: "即将超出完工时限",
  repair_overdue: "完工已超时",
};
async function read(through = items.value[0]?.id) {
  if (!through || saving.value) return;
  saving.value = true;
  try {
    const { data } = await api.put("/notices/read", null, {
      params: { through },
    });
    seen.value = Math.max(seen.value, data.readThrough);
    localStorage.removeItem(key);
  } catch {
    toast("未能保存已读进度，请重试");
  } finally {
    saving.value = false;
  }
}
let stream,
  timer,
  retry,
  seq = 0,
  connected = false;
const pending = new Set();
function notify(event) {
  pending.add(event.id);
  clearTimeout(timer);
  timer = setTimeout(() => {
    inbox();
    refreshOrders(new Set(pending));
    pending.clear();
  }, 150);
}
async function inbox() {
  const id = ++seq;
  try {
    const { data } = await api.get("/notices");
    if (id === seq) {
      items.value = data;
      failed.value = false;
      seen.value = Math.max(seen.value, data[0]?.readThrough || 0);
      // Import the old browser cursor only as far as a currently visible notice.
      const legacy = Number(localStorage.getItem(key));
      if (legacy > 0) {
        const target = data.find((item) => item.id <= legacy);
        if (target?.id > seen.value) read(target.id);
        else localStorage.removeItem(key);
      }
    }
  } catch {
    if (id === seq) failed.value = true;
  }
}
function connect() {
  stream = new EventSource("/api/notices/stream");
  stream.addEventListener("ready", (e) => {
    if (Number(e.data) !== s.user?.id) {
      stream.close();
      location.reload();
      return;
    }
    if (connected) refreshOrders();
    connected = true;
    inbox();
  });
  stream.addEventListener("read", (e) => {
    seen.value = Math.max(seen.value, Number(e.data));
  });
  stream.addEventListener("order", (e) => {
    const event = JSON.parse(e.data);
    if (!event.own) toast(actions[event.kind] + " · #" + event.id);
    notify(event);
  });
  stream.onerror = () => {
    stream.close();
    retry = setTimeout(() => {
      inbox();
      refreshOrders();
      connect();
    }, 15000);
  };
}
function syncVisible() {
  if (!document.hidden) inbox();
}
onMounted(() => {
  document.addEventListener("visibilitychange", syncVisible);
  inbox();
  connect();
});
onUnmounted(() => {
  document.removeEventListener("visibilitychange", syncVisible);
  stream?.close();
  clearTimeout(timer);
  clearTimeout(retry);
  seq++;
});
</script>
<template>
  <Popover v-model:open="open">
    <PopoverTrigger as-child
      ><button
        type="button"
        aria-label="工单通知"
        class="bell"
        :title="count ? '未读通知 ' + count + ' 条' : '工单通知'"
        @click="inbox"
      >
        <Bell :size="18" /><span v-if="s.admin">工单通知</span
        ><i v-if="count">{{ count }}</i>
      </button></PopoverTrigger
    >
    <PopoverContent
      class="noticePanel"
      align="end"
      :collision-padding="12"
      :side-offset="9"
    >
      <div class="noticeHead">
        <strong>工单通知</strong
        ><button v-if="count" :disabled="saving" @click="read()">
          全部标为已读
        </button>
      </div>
      <div class="events">
        <p v-if="failed">暂时无法同步 <button @click="inbox">重试</button></p>
        <p v-else-if="!items.length">暂无通知</p>
        <RouterLink
          v-for="item in items"
          :key="item.id"
          :class="{ unread: item.id > seen }"
          :to="s.home + '/' + item.order_id"
          @click="open = false"
        >
          <span
            >{{ actions[item.kind]
            }}<time>{{ stamp(item.created_at) }}</time></span
          >
          <small>{{ title(item) }}</small>
        </RouterLink>
      </div>
      <button class="mode" @click="toggle">
        <component :is="dark ? Sun : Moon" :size="16" />{{
          dark ? "浅色模式" : "深色模式"
        }}
      </button>
    </PopoverContent>
  </Popover>
</template>
<style scoped>
.bell {
  position: relative;
  width: 32px;
  height: 32px;
  flex: none;
  color: var(--pine);
}
.bell svg {
  display: block;
}
.bell i {
  position: absolute;
  right: -4px;
  top: -2px;
  font: 600 10px/15px var(--num);
  background: #a6432e;
  color: white;
  border-radius: 9px;
  min-width: 15px;
  padding: 0 3px;
}
.noticePanel {
  width: min(336px, calc(100vw - 24px));
  padding: 0;
  overflow: hidden;
}
.noticeHead,
.mode {
  display: flex;
  align-items: center;
  padding: 12px 16px;
  gap: 8px;
}
.noticeHead {
  justify-content: space-between;
  border-bottom: 1px solid var(--rule);
}
.noticeHead button,
.mode,
.events p button {
  font-size: 13px;
  color: var(--pine);
}
.mode {
  border-top: 1px solid var(--rule);
  width: 100%;
  justify-content: flex-start;
}
.events {
  max-height: min(48dvh, 400px);
  overflow: auto;
}
.events a,
.events p {
  display: block;
  padding: 10px 16px;
}
.events a:hover,
.mode:hover {
  background: var(--accent);
}
.events a + a {
  border-top: 1px solid var(--rule);
}
.events span {
  display: flex;
  align-items: center;
  font-weight: 550;
  gap: 6px;
  font-size: 13px;
}
.events .unread span:before {
  content: "";
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--pine);
}
.events time,
.events small {
  font-size: 12px;
  color: var(--muted-foreground);
  font-weight: 400;
}
.events time {
  margin-left: auto;
}
.events small {
  display: block;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.bell span {
  display: none;
}
@media (min-width: 961px) {
  .bell:has(span) {
    width: 100%;
    padding: 0 15px;
    gap: 12px;
    justify-content: flex-start;
    color: var(--muted-foreground);
    height: 41px;
    border-radius: 7px;
  }
  .bell:has(span):hover {
    background: var(--accent);
  }
  .bell span {
    display: inline;
    white-space: nowrap;
  }
  .bell:has(span) i {
    position: static;
    margin-left: auto;
  }
}
@media (min-width: 961px) and (max-width: 1300px) {
  .bell:has(span) {
    gap: 8px;
    padding-inline: 12px 6px;
  }
}
</style>
