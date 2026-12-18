<script setup>
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Progress } from "@/components/ui/progress";
import { Skeleton } from "@/components/ui/skeleton";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog";
import { ref, onMounted, onUnmounted, computed } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useDraftGuard } from "./useDraftGuard";
import {
  ArrowLeft,
  X,
  MapPin,
  Star,
  Check,
  UserRound,
  History,
  CheckCheck,
  Undo2,
  Send,
} from "lucide-vue-next";
import { api, useSession, stamp, title, message, toast } from "./shared";
import OrderPhotos from "./OrderPhotos.vue";
import RepairHelp from "./RepairHelp.vue";
import PhotoPicker from "./PhotoPicker.vue";
import { onOrderChange } from "./live";
import Status from "./Status.vue";
const emit = defineEmits(["close", "changed"]);
const s = useSession(),
  route = useRoute(),
  router = useRouter(),
  id = route.params.id;
const url = "/repair_orders/" + id;
const o = ref(null),
  admins = ref([]),
  assignee = ref(""),
  busy = ref(false),
  error = ref(""),
  result = ref(""),
  rating = ref(0),
  content = ref(""),
  photos = ref([]),
  working = ref(false),
  percent = ref(0);
const mine = computed(() => o.value?.assignee_id === s.user.id);
const canAct = computed(
  () =>
    o.value &&
    (o.value.status === "PENDING" ||
      (mine.value && ["ASSIGNED", "IN_PROGRESS"].includes(o.value.status))),
);
const summary = computed(
  () =>
    o.value.result_desc ||
    {
      PENDING: "已收到报修，等待管理员派单。",
      ASSIGNED: "已派给" + o.value.assignee + "，等待接单。",
      IN_PROGRESS: o.value.assignee + "已接单，正在处理。",
      CANCELED: "报修已撤回。",
    }[o.value.status],
);
const steps = ["已提交", "已派单", "维修中", "已完成"];
const step = computed(() =>
  ["PENDING", "ASSIGNED", "IN_PROGRESS", "COMPLETED"].indexOf(o.value?.status),
);
let refresh,
  request = 0;
useDraftGuard(
  () =>
    Boolean(
      result.value.trim() ||
      content.value.trim() ||
      rating.value ||
      assignee.value ||
      photos.value.length ||
      working.value,
    ),
  () => busy.value,
);
async function load() {
  if (busy.value) return;
  const current = ++request;
  try {
    const { data } = await api.get(url);
    if (current !== request) return;
    o.value = data;
    error.value = "";
    if (s.admin && data.status === "PENDING") {
      const response = await api.get("/admins");
      if (current === request) admins.value = response.data;
    }
  } catch (e) {
    if (current === request) error.value = message(e);
  }
}
onOrderChange((ids) => {
  if (!ids || ids.has(+id)) load();
});
onMounted(() => {
  load();
  if (!s.admin)
    refresh = setInterval(() => {
      if (
        document.visibilityState === "visible" &&
        step.value >= 0 &&
        step.value < 3
      )
        load();
    }, 15000);
  window.addEventListener("focus", load);
});
onUnmounted(() => {
  clearInterval(refresh);
  window.removeEventListener("focus", load);
});
async function act(action) {
  if (busy.value || working.value) return;
  ++request;
  busy.value = true;
  error.value = "";
  try {
    const payload = {
      version: o.value.version,
      assigneeId: assignee.value || null,
      resultDesc: result.value.trim(),
      rating: rating.value,
      content: content.value.trim(),
    };
    const upload = action === "complete" && photos.value.length > 0;
    const body = upload ? new FormData() : payload;
    if (upload) {
      body.append("version", payload.version);
      body.append("resultDesc", payload.resultDesc);
      photos.value.forEach((file) => body.append("image", file));
    }
    percent.value = 0;
    const { data } = await api.post(url + "/" + action, body, {
      timeout: upload ? 90000 : 15000,
      onUploadProgress: (e) =>
        (percent.value = Math.round((e.progress || 0) * 100)),
    });
    photos.value = [];
    result.value = "";
    content.value = "";
    rating.value = 0;
    assignee.value = "";
    o.value = data;
    emit("changed");
    toast(
      {
        assign: "已派单",
        accept: "接单成功",
        complete: "维修已完成",
        review: "已提交评价",
        cancel: "工单已撤回",
      }[action],
    );
  } catch (e) {
    if (e.response?.status === 409) {
      busy.value = false;
      await load();
      emit("changed");
    }
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
function back() {
  if (s.admin) emit("close");
  else router.replace({ path: s.home, query: route.query });
}
</script>
<template>
  <article class="detail" :class="{ drawer: s.admin }">
    <header class="detailsHead">
      <button @click="back" :aria-label="s.admin ? '关闭详情' : '我的报修'">
        <X v-if="s.admin" /><template v-else
          ><ArrowLeft />我的报修</template
        ></button
      ><small>{{ o?.orderNo }}</small>
    </header>
    <div class="loading" v-if="!o && !error">
      <Skeleton class="h-7 w-2/3" /><Skeleton class="h-5 w-1/2" /><Skeleton
        class="h-48 w-full"
      />
    </div>
    <div v-else-if="!o" class="empty">
      {{ error || "正在加载…" }}<button v-if="error" @click="load">重试</button>
    </div>
    <template v-else>
      <div class="detailBody">
        <div class="detailTitle">
          <h1>{{ title(o) }}</h1>
          <Status :state="o.status" />
        </div>
        <div class="metadata">
          <MapPin />{{ o.building }} · {{ o.room }}<i />{{ o.category
          }}<template v-if="s.admin"
            ><i /><UserRound />{{ o.reporter }}</template
          >
        </div>
        <p
          v-if="step >= 0 && step < 3 && o.dueAt"
          class="target"
          :class="o.attention"
        >
          {{ o.priority }} · {{ step === 2 ? "完工" : "接单" }}期限
          {{ stamp(o.dueAt) }}
          <strong v-if="o.attention">{{
            o.attention === "overdue" ? "已超时" : "即将超时"
          }}</strong>
        </p>
        <div class="tracker" v-if="!s.admin && step >= 0">
          <Progress
            aria-label="报修处理阶段"
            :aria-valuetext="steps[step]"
            :model-value="(step * 100) / 3"
            class="stageLine"
          />
          <ol>
            <li
              v-for="(v, i) in steps"
              :key="v"
              :class="{ reached: i <= step, now: i === step }"
              :aria-current="i === step ? 'step' : undefined"
            >
              <span><Check v-if="i < step" /></span>{{ v }}
            </li>
          </ol>
        </div>
        <div
          class="outcome"
          aria-live="polite"
          v-if="!s.admin || o.result_desc"
        >
          <strong v-if="o.result_desc">维修结果</strong>{{ summary }}
        </div>
        <p class="description" v-if="o.description !== title(o)">
          {{
            o.description.slice(title(o).length).replace(/^[，。！；,\s]+/, "")
          }}
        </p>
        <OrderPhotos :order="o" />
        <RepairHelp
          v-if="s.admin && mine && o.status === 'IN_PROGRESS'"
          :key="o.id"
          :order="o"
        />
        <section>
          <h2><History />处理记录</h2>
          <ol class="timeline">
            <li v-for="(log, i) in o.logs" :key="i">
              <span class="point"><Check v-if="i === 0" /></span
              ><span>{{
                log.action === "assign" ? log.note : log.name + " · " + log.note
              }}</span
              ><time>{{ stamp(log.created_at) }}</time>
            </li>
          </ol>
        </section>
        <section v-if="o.rating">
          <h2>维修评价</h2>
          <div class="stars">
            <Star v-for="n in 5" :key="n" :class="{ gold: n <= o.rating }" /><b
              >{{ o.rating }} 分</b
            >
          </div>
          <p>{{ o.content }}</p>
        </section>
        <form
          class="review"
          v-else-if="!s.admin && o.status === 'COMPLETED'"
          @submit.prevent="act('review')"
        >
          <h2>这次维修，你满意吗？</h2>
          <div class="stars">
            <button
              v-for="n in 5"
              :key="n"
              :aria-label="n + ' 星'"
              :aria-pressed="n === rating"
              type="button"
              @click="rating = n"
            >
              <Star :class="{ gold: n <= rating }" />
            </button>
          </div>
          <Textarea
            rows="3"
            v-model="content"
            maxlength="300"
            aria-label="评价内容"
            placeholder="补充评价（选填）"
          />
          <Button type="submit" class="primary" :disabled="!rating || busy"
            ><Send />提交评价</Button
          >
        </form>
        <AlertDialog v-if="!s.admin && o.status === 'PENDING'">
          <AlertDialogTrigger as-child
            ><Button variant="outline" class="withdraw" :disabled="busy"
              ><Undo2 />撤回报修</Button
            ></AlertDialogTrigger
          >
          <AlertDialogContent class="max-w-[min(92vw,410px)] rounded-xl">
            <AlertDialogHeader
              ><AlertDialogTitle>撤回这张工单？</AlertDialogTitle>
              <AlertDialogDescription
                >{{
                  o.orderNo
                }}
                撤回后将停止派单。如仍需维修，请重新提交。</AlertDialogDescription
              ></AlertDialogHeader
            >
            <AlertDialogFooter
              ><AlertDialogCancel>保留工单</AlertDialogCancel
              ><AlertDialogAction class="cancelAction" @click="act('cancel')"
                >确认撤回</AlertDialogAction
              ></AlertDialogFooter
            >
          </AlertDialogContent>
        </AlertDialog>
      </div>
      <p class="error" v-if="error" role="alert">{{ error }}</p>
      <footer v-if="s.admin && canAct" class="operations">
        <form v-if="o.status === 'PENDING'" @submit.prevent="act('assign')">
          <label
            >指派处理人<select v-model="assignee" required>
              <option value="" disabled>请选择维修人员</option>
              <option v-for="a in admins" :key="a.id" :value="a.id">
                {{ a.name }}{{ a.id === s.user.id ? "（我）" : "" }}
              </option>
            </select></label
          >
          <Button type="submit" class="primary" :disabled="busy || !assignee"
            ><Send />确认派单</Button
          >
        </form>
        <Button
          type="submit"
          class="primary"
          v-else-if="o.status === 'ASSIGNED'"
          :disabled="busy"
          @click="act('accept')"
          ><Check />确认接单</Button
        >
        <form v-else @submit.prevent="act('complete')">
          <label
            >维修结果<Textarea
              v-model="result"
              required
              minlength="5"
              maxlength="500"
              rows="2"
              placeholder="填写处理方式和维修结果（至少 5 个字）"
          /></label>
          <RepairHelp
            report
            :order="o"
            :notes="result"
            :disabled="busy"
            @apply="result = $event"
          />
          <PhotoPicker
            v-model="photos"
            v-model:working="working"
            :disabled="busy"
            compact
          />
          <progress
            v-if="busy && photos.length"
            aria-label="完工照片上传进度"
            :value="percent"
            max="100"
          ></progress>
          <Button
            type="submit"
            class="primary"
            :disabled="busy || working || result.trim().length < 5"
            ><CheckCheck />确认完成维修</Button
          >
        </form>
      </footer>
    </template>
  </article>
</template>
<style scoped>
.target {
  margin-top: 6px;
  font-size: 12px;
  color: var(--muted-foreground);
}
.target.soon strong {
  color: #b46700;
}
.target.overdue strong {
  color: var(--destructive);
}
progress {
  width: 100%;
  accent-color: var(--pine);
}
.drawer .detailBody:has(.target) :deep(.photo img) {
  height: clamp(120px, 16vh, 180px);
}
</style>
