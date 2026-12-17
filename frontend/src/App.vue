<script setup>
import { useSession, notice, message, toast } from "./shared";
import { confirmLeave } from "./useDraftGuard";
import { useRouter } from "vue-router";
import {
  ClipboardList,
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
  <div v-else-if="s.user" :class="s.admin ? 'office' : 'student'">
    <aside v-if="s.admin" class="rail">
      <RouterLink :to="s.home"><Brand /></RouterLink>
      <nav>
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
          ><UserRoundCheck />分给我的</RouterLink
        >
        <RouterLink to="/admin/stats" active-class="active"
          ><ChartNoAxesColumn />维修统计</RouterLink
        >
      </nav>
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
      <RouterLink :to="s.home"><Brand /></RouterLink>
      <nav>
        <NoticeBell /><RouterLink to="/my/orders"
          ><ClipboardList />我的报修</RouterLink
        ><RouterLink to="/profile" title="个人中心"
          ><UserRound />个人中心</RouterLink
        >
      </nav>
    </header>
    <RouterView
      :key="
        !s.admin && $route.params.id ? $route.path : $route.matched[0]?.path
      "
      @logout="leave"
    />
  </div>
  <div role="status" class="toast" v-if="notice">{{ notice }}</div>
</template>
<style scoped>
@media (min-width: 961px) {
  .rail :deep(.bell) {
    margin-top: auto;
    margin-bottom: 12px;
  }
  .rail .identity {
    margin-top: 0;
  }
}
@media (max-width: 960px) {
  .rail :deep(.bell) {
    margin-left: auto;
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
</style>
