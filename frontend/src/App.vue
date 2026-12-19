<script setup>
import { api, useSession, notice, message, toast } from "./shared";
import { confirmLeave } from "./useDraftGuard";
import { useRoute, useRouter } from "vue-router";
import { watch, provide, ref, computed } from "vue";
import DispatchPanel from "./DispatchPanel.vue";
import { onOrderChange, refreshOrders } from "./live";
import {
  MessagesSquare,
  ClipboardList,
  PanelLeft,
  ChevronRight,
  Boxes,
  MonitorCog,
  Settings2,
  ChartNoAxesColumn,
  UserRound,
  LogOut,
  Inbox,
  UserRoundCheck,
} from "lucide-vue-next";
import NoticeBell from "./NoticeBell.vue";
import Brand from "./Brand.vue";
const s = useSession(),
  router = useRouter();
const assistant = ref(),
  collapsed = ref(false),
  route = useRoute();
const section = computed(
  () =>
    ({
      assets: "设备档案",
      stock: "物资库存",
      stats: "维修统计",
      settings: "系统管理",
      profile: "个人中心",
    })[route.path.split("/").pop()] ||
    (route.query.assignedToMe ? "分给我的" : "维修工单"),
);
const today = new Intl.DateTimeFormat("zh-CN", {
  timeZone: "Asia/Shanghai",
  month: "long",
  day: "numeric",
  weekday: "long",
}).format(new Date());
const workload = ref(null);
let revision = 0;
async function loadWorkload() {
  const token = ++revision;
  if (!s.admin) {
    workload.value = null;
    return;
  }
  try {
    const { data } = await api.get("/admins");
    if (token === revision)
      workload.value = data.find((worker) => worker.id === s.user?.id)?.active;
  } catch {
    if (token === revision) workload.value = null;
  }
}
watch(() => s.user?.id, loadWorkload, { immediate: true });
onOrderChange(loadWorkload);
function openAssistant(preset) {
  assistant.value?.open(typeof preset === "string" ? preset : "");
}
provide("openAssistant", openAssistant);
async function leave() {
  if (!confirmLeave()) return;
  try {
    await s.logout();
    router.replace("/login");
  } catch (e) {
    toast(message(e));
  }
}
</script>
<template>
  <div v-if="$route.path === '/login'"><RouterView /></div>
  <div
    v-else-if="s.user"
    :class="[
      s.admin ? 'office' : 'student',
      { docked: assistant?.docked, collapsed },
    ]"
  >
    <aside v-if="s.admin" class="rail">
      <RouterLink :to="s.home"><Brand /></RouterLink>
      <nav>
        <small>工单管理</small>
        <RouterLink
          :to="s.home"
          :class="{
            active:
              $route.path.startsWith(s.home) && !$route.query.assignedToMe,
          }"
          ><Inbox />维修工单</RouterLink
        >
        <RouterLink
          to="/admin/orders?assignedToMe=true"
          :class="{
            active: $route.path.startsWith(s.home) && $route.query.assignedToMe,
          }"
          ><UserRoundCheck />分给我的<span
            v-if="workload != null"
            class="myCount"
            title="待接单和维修中"
            >{{ workload }}</span
          ></RouterLink
        >
        <RouterLink to="/admin/stats" active-class="active"
          ><ChartNoAxesColumn />维修统计</RouterLink
        >
        <small>资产管理</small>
        <RouterLink to="/admin/assets" active-class="active"
          ><MonitorCog />设备档案</RouterLink
        >
        <RouterLink to="/admin/stock" active-class="active"
          ><Boxes />物资库存</RouterLink
        >
        <small>设置</small>
        <RouterLink to="/admin/settings" active-class="active"
          ><Settings2 />系统管理</RouterLink
        >
      </nav>
      <button
        class="assistantEntry"
        @click="openAssistant"
        aria-label="助手"
        title="助手"
      >
        <MessagesSquare /><span>助手</span>
      </button>
      <NoticeBell />
      <div class="identity">
        <RouterLink to="/profile"
          ><span class="avatar">{{ s.user.name[0] }}</span>
          <div>{{ s.user.name }}<small>管理员</small></div></RouterLink
        ><button title="退出登录" aria-label="退出登录" @click="leave">
          <LogOut />
        </button>
      </div>
    </aside>
    <header v-else class="mast">
      <RouterLink :to="s.home"
        ><Brand /><span class="ecnuName">华东师范大学</span></RouterLink
      >
      <nav>
        <button
          class="assistantEntry"
          @click="openAssistant"
          aria-label="助手"
          title="助手"
        >
          <MessagesSquare /><span>助手</span>
        </button>
        <NoticeBell /><RouterLink to="/my/orders"
          ><ClipboardList />我的报修</RouterLink
        ><RouterLink to="/profile" title="个人中心"
          ><UserRound />个人中心</RouterLink
        >
      </nav>
    </header>
    <DispatchPanel
      ref="assistant"
      :key="s.user.id"
      @assigned="refreshOrders()"
    />
    <div class="pageArea">
      <div v-if="s.admin" class="officeBar">
        <button
          type="button"
          aria-label="切换侧栏"
          :aria-expanded="!collapsed"
          @click="collapsed = !collapsed"
        >
          <PanelLeft />
        </button>
        <span>华师大后勤管理</span><ChevronRight /><b
          aria-hidden="true"
          :data-title="section"
        ></b
        ><time>{{ today }}</time>
        <button v-if="collapsed" @click="openAssistant" aria-label="打开助手">
          <MessagesSquare />
        </button>
      </div>
      <RouterView
        :key="
          !s.admin && $route.params.id ? $route.path : $route.matched[0]?.path
        "
        @logout="leave"
      />
    </div>
  </div>
  <div role="status" class="toast" v-if="notice">{{ notice }}</div>
</template>
<style scoped>
.assistantEntry {
  font-size: inherit;
  color: var(--pine);
  gap: 8px;
  min-height: 34px;
}
.rail .assistantEntry {
  margin-top: auto;
  justify-content: flex-start;
  padding: 0 15px;
  gap: 12px;
  height: 41px;
  border-radius: 7px;
}
.rail .assistantEntry:hover {
  background: var(--accent);
}
@media (max-width: 960px) {
  .rail .assistantEntry {
    margin-left: auto;
    margin-top: 0;
    padding: 0 4px;
  }
}
@media (max-width: 760px) {
  .rail .assistantEntry span,
  .mast .assistantEntry span {
    display: none;
  }
  .mast .assistantEntry svg {
    display: block;
    width: 17px;
  }
  .mast .assistantEntry {
    width: 22px;
  }
  .mast nav {
    gap: 9px;
  }
}
@media (max-width: 380px) {
  .mast nav {
    gap: 5px;
    font-size: 12px;
  }
  .mast :deep(.brand) {
    font-size: 16px;
  }
}

@media (min-width: 961px) {
  .rail :deep(.bell) {
    margin-top: 0;
    margin-bottom: 12px;
  }
  .rail .identity {
    margin-top: 0;
  }
}
@media (max-width: 960px) {
  .rail :deep(.bell) {
    margin-left: 0;
  }
  .rail .identity {
    margin-left: 0;
  }
}
@media (min-width: 761px) and (max-width: 895px) {
  .rail {
    gap: 10px;
  }
  .rail nav a {
    gap: 6px;
    padding: 0 9px;
  }
  .identity a div {
    display: none;
  }
}
.mast nav,
.identity {
  align-items: center;
}
@media (max-width: 480px) {
  .mast {
    padding-inline: 12px;
  }
  .mast nav {
    gap: 9px;
  }
}
@media (max-width: 360px) {
  .mast nav {
    gap: 5px;
  }
  .mast :deep(.brand) {
    font-size: 17px;
  }
}
@media (min-width: 761px) and (max-width: 960px) {
  .rail {
    flex-wrap: wrap;
    gap: 6px;
  }
  .rail nav {
    order: 3;
    width: 100%;
    justify-content: space-between;
  }
}
@media (max-width: 760px) {
  .rail nav {
    overflow-x: auto;
    gap: 2px;
  }
  .rail nav a {
    flex-shrink: 0;
    font-size: 12px;
    flex-direction: column;
    gap: 3px;
    padding: 0 2px;
    height: 48px;
    white-space: nowrap;
  }
  .rail nav svg {
    width: 17px;
    height: 17px;
  }
}
</style>
