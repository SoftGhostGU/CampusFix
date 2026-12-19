import { createApp } from "vue";
import { createPinia } from "pinia";
import { createRouter, createWebHistory } from "vue-router";
import { useSession, api } from "./shared";
import App from "./App.vue";
import Login from "./Login.vue";
import Queue from "./Queue.vue";
import Detail from "./Detail.vue";
import Report from "./Report.vue";
import Profile from "./Profile.vue";
import Stats from "./Stats.vue";
import "@fontsource-variable/noto-sans-sc";
import "./theme.css";
import "./style.css";
import "./dark.css";
import "./assistant.css";
import "./workspace.css";

document.documentElement.dataset.theme =
  localStorage.getItem("campusfix:theme") || "light";

const app = createApp(App).use(createPinia());
const session = useSession();
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/login", component: Login },
    { path: "/admin/orders/:id?", component: Queue },
    { path: "/admin/assets", component: () => import("./Assets.vue") },
    { path: "/admin/stock", component: () => import("./Stock.vue") },
    { path: "/admin/settings", component: () => import("./Settings.vue") },
    { path: "/admin/stats", component: Stats },
    { path: "/my/orders", component: Queue },
    { path: "/my/orders/new", component: Report },
    { path: "/my/orders/:id", component: Detail },
    { path: "/profile", component: Profile },
    { path: "/:pathMatch(.*)*", redirect: "/login" },
  ],
});
router.beforeEach(async (to) => {
  if (!session.checked) await session.restore();
  if (!session.user)
    return (
      to.path === "/login" || { path: "/login", query: { next: to.fullPath } }
    );
  if (
    session.admin &&
    to.path === "/my/orders/new" &&
    typeof to.query.asset === "string"
  )
    return { path: "/admin/assets", query: { code: to.query.asset } };
  if (
    to.path === "/login" ||
    (to.path.startsWith("/admin") && !session.admin) ||
    (to.path.startsWith("/my") && session.admin)
  )
    return session.home;
  if (
    [
      "/my/orders/new",
      "/admin/stats",
      "/admin/assets",
      "/admin/orders",
      "/my/orders",
    ].includes(to.path)
  ) {
    try {
      session.options = (await api.get("/options")).data;
    } catch {
      /* Keep the last loaded choices offline. */
    }
  }
  return true;
});
api.interceptors.response.use(
  (r) => r,
  (err) => {
    if (err.response?.status === 401 && session.user) {
      session.pendingDraft = null;
      session.user = null;
      router.replace("/login");
    }
    return Promise.reject(err);
  },
);
app.use(router).mount("#app");
