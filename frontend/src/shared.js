import axios from "axios";
import { defineStore } from "pinia";
import { ref } from "vue";
import {
  Droplets,
  Zap,
  DoorOpen,
  Armchair,
  Shapes,
  Snowflake,
  KeyRound,
  Projector,
} from "lucide-vue-next";
export const api = axios.create({ baseURL: "/api", timeout: 15000 });
api.interceptors.request.use(async (config) => {
  if (config.method !== "get") {
    const { data } = await api.get("/auth/csrf");
    config.headers[data.headerName] = data.token;
  }
  return config;
});
export const useSession = defineStore("session", {
  state: () => ({
    user: null,
    checked: false,
    pendingDraft: null,
    options: { buildings: [], categories: [] },
  }),
  getters: {
    admin: (s) => s.user?.role === "ADMIN",
    home() {
      return this.admin ? "/admin/orders" : "/my/orders";
    },
  },
  actions: {
    async restore() {
      try {
        const { data } = await api.get("/me");
        this.options = (await api.get("/options")).data;
        this.user = data;
      } catch {
        this.pendingDraft = null;
        this.user = null;
      }
      this.checked = true;
    },
    async logout() {
      await api.post("/auth/logout");
      this.pendingDraft = null;
      this.user = null;
    },
  },
});
export const icons = {
  水暖: Droplets,
  电气: Zap,
  门窗: DoorOpen,
  家具: Armchair,
  空调: Snowflake,
  门禁: KeyRound,
  多媒体: Projector,
  其他: Shapes,
};
export const labels = {
  PENDING: "待派单",
  RETURNED: "待补充",
  ASSIGNED: "待接单",
  IN_PROGRESS: "维修中",
  COMPLETED: "已完成",
  CANCELED: "已取消",
};
export const title = (o) =>
  o.description.split(/[，。！；\n,]/).find((v) => v.trim()) || o.description;
export function stamp(value) {
  const d = new Date(value);
  return d.toLocaleString("sv-SE", { timeZone: "Asia/Shanghai" }).slice(5, 16);
}
export function day(offset = 0) {
  return new Date(Date.now() + 28800000 - offset * 86400000)
    .toISOString()
    .slice(0, 10);
}
export function message(e) {
  const error = e.response?.data;
  if (error?.traceId && error?.message) return error.message;
  return (
    {
      400: "请检查输入内容",
      401: "账号或密码错误",
      403: "登录已过期或无操作权限，请刷新",
      404: "未找到工单",
      409: "工单已更新，请核对最新状态",
      413: "图片超过 5 MiB 或像素过高",
      415: "请选择有效的 JPG 或 PNG 图片",
    }[e.response?.status] || "请求失败，请检查网络后重试"
  );
}
export const notice = ref("");
let timer;
export function toast(s) {
  notice.value = s;
  clearTimeout(timer);
  timer = setTimeout(() => (notice.value = ""), 2300);
}
