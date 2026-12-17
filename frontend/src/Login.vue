<script setup>
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ref } from "vue";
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
const username = ref(""),
  password = ref(""),
  visible = ref(false),
  busy = ref(false),
  error = ref("");
const route = useRoute(),
  router = useRouter(),
  s = useSession();
function parallax(e) {
  if (
    e.pointerType !== "mouse" ||
    !matchMedia(
      "(min-width: 961px) and (prefers-reduced-motion: no-preference)",
    ).matches
  )
    return;
  const el = e.currentTarget;
  el.style.setProperty("--dx", (e.clientX / innerWidth - 0.5) * 14 + "px");
  el.style.setProperty("--dy", (e.clientY / innerHeight - 0.5) * 12 + "px");
}
function resetPhoto(e) {
  e.currentTarget.style.removeProperty("--dx");
  e.currentTarget.style.removeProperty("--dy");
}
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
    await router.replace(next.startsWith(s.home + "/") ? next : s.home);
  } catch (e) {
    error.value = message(e);
    password.value = "";
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <main class="login" @pointermove="parallax" @pointerleave="resetPhoto">
    <section>
      <Brand />
      <form @submit.prevent="login">
        <h1>登录校园报修</h1>
        <p>使用校园账号登录，提交报修或处理工单。</p>
        <Label for="username">账号</Label>
        <div class="credential">
          <UserRound /><Input
            id="username"
            v-model="username"
            autocomplete="username"
            placeholder="请输入账号"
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
      <small>校园后勤服务中心</small>
    </section>
    <figure>
      <img src="/campus.webp" alt="傍晚松树掩映下的校园教学楼和连廊" />
    </figure>
  </main>
</template>
