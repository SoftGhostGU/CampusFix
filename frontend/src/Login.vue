<script setup>
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ref } from "vue";
import { useEventListener } from "@vueuse/core";
import { useRoute, useRouter } from "vue-router";
import {
  ArrowRight,
  Eye,
  EyeOff,
  UserRound,
  LockKeyhole,
} from "lucide-vue-next";
import Brand from "./Brand.vue";
import { api, useSession, message } from "./shared";
const viewport = window.visualViewport;
const compact = ref((viewport?.height ?? innerHeight) <= 540);
useEventListener(viewport || window, "resize", () => {
  compact.value = (viewport?.height ?? innerHeight) <= 540;
});
const username = ref(""),
  password = ref(""),
  visible = ref(false),
  busy = ref(false),
  error = ref("");
const route = useRoute(),
  router = useRouter(),
  s = useSession();
async function login() {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  try {
    await api.post(
      "/auth/login",
      new URLSearchParams({
        username: username.value.trim(),
        password: password.value,
      }),
    );
    await s.restore();
    if (!s.user) throw Error();
    const next = String(route.query.next || "");
    const assetLink = /^\/my\/orders\/new\?asset=[A-Z0-9-]{3,24}$/.test(next);
    await router.replace(
      assetLink || next.startsWith(s.home + "/") ? next : s.home,
    );
  } catch (e) {
    error.value = message(e);
    password.value = "";
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <main class="login" :class="{ compact }">
    <section>
      <Brand />
      <form @submit.prevent="login">
        <h1>华东师大校园报修</h1>
        <p>使用演示账号，处理闵行、普陀两校区的报修。</p>
        <Label for="username">账号</Label>
        <div class="credential">
          <UserRound /><Input
            id="username"
            v-model="username"
            autocomplete="username"
            placeholder="请输入演示账号"
            required
          />
        </div>
        <Label for="password">密码</Label>
        <div class="credential">
          <LockKeyhole /><Input
            id="password"
            v-model="password"
            :type="visible ? 'text' : 'password'"
            autocomplete="current-password"
            placeholder="请输入密码"
            required
          /><button
            type="button"
            :aria-label="visible ? '隐藏密码' : '显示密码'"
            @click="visible = !visible"
          >
            <EyeOff v-if="visible" /><Eye v-else />
          </button>
        </div>
        <p class="error" role="alert" v-if="error">{{ error }}</p>
        <Button type="submit" class="primary" :disabled="busy"
          >{{ busy ? "正在登录…" : "登录" }}<ArrowRight
        /></Button>
      </form>
      <small>华东师范大学 · JavaEE 课程项目，非校方报修入口</small>
    </section>
    <figure>
      <img src="/campus.webp" alt="傍晚松树掩映下的校园教学楼和连廊" />
    </figure>
  </main>
</template>

<style scoped>
@media (max-width: 760px) {
  .login .credential input {
    font-size: 16px;
  }
  .login > section {
    height: auto;
  }
}
@media (max-width: 760px) {
  .login.compact:focus-within > figure,
  .login.compact:focus-within .brand,
  .login.compact:focus-within form > :is(h1, p:not(.error)) {
    display: none;
  }
  .login.compact:focus-within {
    min-height: 0;
  }
  .login.compact:focus-within > section {
    padding-block: 8px;
    gap: 0;
  }
  .login.compact:focus-within label {
    margin: 6px 0 4px;
  }
  .login.compact:focus-within .primary {
    margin-top: 12px;
  }
  .login.compact .credential input {
    height: 42px;
  }
}
</style>
