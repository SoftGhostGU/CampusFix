<script setup>
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { reactive, ref } from "vue";
import {
  ArrowLeft,
  UserRound,
  Mail,
  Phone,
  Save,
  LogOut,
} from "lucide-vue-next";
import { useSession, api, toast, message } from "./shared";
const s = useSession(),
  busy = ref(false),
  err = ref("");
const fields = reactive({
  name: s.user.name,
  phone: s.user.phone || "",
  email: s.user.email || "",
});
defineEmits(["logout"]);
async function save() {
  busy.value = true;
  try {
    s.user = (await api.patch("/me", fields)).data;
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
  <main class="editor">
    <RouterLink :to="s.home" class="back"><ArrowLeft />返回工单</RouterLink>
    <h1>个人中心</h1>
    <form @submit.prevent="save">
      <div class="account">
        <span class="avatar">{{ s.user.name[0] }}</span
        >{{ s.user.username }} · {{ s.admin ? "管理员" : "普通用户" }}
      </div>
      <label
        ><UserRound />姓名<Input v-model="fields.name" required maxlength="40"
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
      <Button type="submit" class="primary" :disabled="busy"
        ><Save />保存修改</Button
      >
      <button type="button" class="logout" @click="$emit('logout')">
        <LogOut />退出登录
      </button>
    </form>
  </main>
</template>
