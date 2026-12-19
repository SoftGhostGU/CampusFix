<script setup>
import { onOrderChange } from "./live";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { reactive, ref, onMounted, computed } from "vue";
import OrderSummary from "./OrderSummary.vue";
import { Skeleton } from "@/components/ui/skeleton";
import {
  ArrowLeft,
  UserRound,
  Mail,
  Phone,
  Save,
  LogOut,
  ChevronRight,
} from "lucide-vue-next";
import { useSession, api, toast, message } from "./shared";
import { useDraftGuard } from "./useDraftGuard";
const s = useSession(),
  busy = ref(false),
  err = ref("");
const fields = reactive({
  name: s.user.name,
  phone: s.user.phone || "",
  email: s.user.email || "",
});
defineEmits(["logout"]);
const scope = s.admin ? { assignedToMe: "true" } : {};
const recent = ref(null);
const loadError = ref("");
async function loadRecent() {
  loadError.value = "";
  try {
    recent.value = (
      await api.get("/repair_orders", { params: { ...scope, size: 5 } })
    ).data.items;
  } catch (e) {
    loadError.value = message(e);
  }
}
onMounted(loadRecent);
onOrderChange(loadRecent);
const dirty = computed(() =>
  Object.keys(fields).some((key) => fields[key] !== (s.user?.[key] ?? "")),
);
useDraftGuard(
  () => dirty.value,
  () => busy.value,
);
async function save() {
  if (busy.value || !dirty.value) return;
  busy.value = true;
  try {
    const submitted = { ...fields };
    s.user = (await api.patch("/me", submitted)).data;
    for (const key of Object.keys(fields))
      if (fields[key] === submitted[key]) fields[key] = s.user[key] ?? "";
    err.value = "";
    toast("个人资料已保存");
  } catch (e) {
    err.value = message(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <main class="editor profilePage">
    <RouterLink :to="s.home" class="back"><ArrowLeft />返回工单</RouterLink>
    <h1>个人中心</h1>
    <div class="profileGrid">
      <form @submit.prevent="save">
        <div class="account">
          <span class="avatar">{{ s.user.name[0] }}</span>{{
            s.user.username
          }}
          · {{ s.admin ? "管理员" : "普通用户" }}
        </div>
        <label
          ><UserRound />姓名<Input
            v-model="fields.name"
            required
            maxlength="40"
        /></label>
        <label
          ><Phone />手机号<Input
            v-model="fields.phone"
            type="tel"
            pattern="[0-9]{11}"
            maxlength="11"
            placeholder="11 位手机号（选填）"
        /></label>
        <label
          ><Mail />邮箱<Input
            v-model="fields.email"
            type="email"
            maxlength="120"
            placeholder="联系邮箱（选填）"
        /></label>
        <p class="error" v-if="err">{{ err }}</p>
        <Button type="submit" class="primary" :disabled="busy || !dirty"
          ><Save />保存修改</Button
        >
        <button type="button" class="logout" @click="$emit('logout')">
          <LogOut />退出登录
        </button>
      </form>
      <section>
        <div class="summaryHead">
          <h2>{{ s.admin ? "最近分给我的工单" : "最近报修" }}</h2>
          <RouterLink :to="{ path: s.home, query: scope }"
            >查看全部<ChevronRight :size="14"
          /></RouterLink>
        </div>
        <p v-if="loadError" class="error" role="alert">
          {{ loadError }}
          <button type="button" @click="loadRecent">重试</button>
        </p>
        <OrderSummary
          v-else-if="recent"
          :orders="recent"
          :query="scope"
          :label="s.admin ? '最近分给我的工单' : '最近报修'"
          :empty="s.admin ? '暂时没有分给你的工单' : '还没有报修记录'"
        />
        <Skeleton v-else class="mt-4 h-36 w-full" />
      </section>
    </div>
  </main>
</template>
<style scoped>
.profileGrid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 32px;
}
@media (min-width: 1100px) {
  .profilePage {
    width: 100%;
    max-width: 1180px;
    margin-block: 0;
  }
  .profileGrid {
    grid-template-columns: minmax(300px, 2fr) minmax(510px, 3fr);
    gap: 4vw;
  }
}
</style>
