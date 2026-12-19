<script setup>
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import OrderProgress from "./OrderProgress.vue";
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
import { inject, ref, onMounted, onUnmounted, computed } from "vue";
import { useRoute, useRouter } from "vue-router";
import { useDraftGuard } from "./useDraftGuard";
import {
  ArrowLeft,
  X,
  MapPin,
  Star,
  Check,
  ChevronUp,
  ChevronDown,
  History,
  CheckCheck,
  Undo2,
  Send,
} from "lucide-vue-next";
import { api, useSession, stamp, title, message, toast } from "./shared";
import OrderPhotos from "./OrderPhotos.vue";
import RepairHelp from "./RepairHelp.vue";
import MaterialPicker from "./MaterialPicker.vue";
import PhotoPicker from "./PhotoPicker.vue";
import { onOrderChange } from "./live";
import Status from "./Status.vue";
defineProps({
  hasPrevious: Boolean,
  hasNext: Boolean,
  moved: String,
  nextAvailable: Boolean,
});
const ratingText = ["", "很不满意", "不满意", "一般", "满意", "很满意"];
const emit = defineEmits(["close", "changed", "step", "continue"]);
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
  percent = ref(0),
  mode = ref(""),
  reason = ref(""),
  materials = ref([]);
function switchMode(value) {
  mode.value = value;
  reason.value = "";
  assignee.value = "";
  error.value = "";
}
const mine = computed(() => o.value?.assignee_id === s.user.id);
const canAct = computed(
  () =>
    o.value &&
    (["PENDING", "ASSIGNED"].includes(o.value.status) ||
      (mine.value && ["ASSIGNED", "IN_PROGRESS"].includes(o.value.status))),
);
const summary = computed(
  () =>
    o.value.result_desc ||
    {
      PENDING: "已收到报修，等待管理员派单。",
      RETURNED: o.value.logs[0]?.note || "请补充报修信息。",
      ASSIGNED: "已派给" + o.value.assignee + "，等待接单。",
      IN_PROGRESS:
        o.value.assignee + "已接单，正在处理" + o.value.category + "故障。",
      CANCELED: "报修已撤回。",
    }[o.value.status],
);
const openAssistant = inject("openAssistant");
const step = computed(() =>
  ["PENDING", "ASSIGNED", "IN_PROGRESS", "COMPLETED"].indexOf(o.value?.status),
);
let refresh,
  request = 0;
useDraftGuard(
  () =>
    Boolean(
      reason.value.trim() ||
      materials.value.length ||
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
    if (o.value && o.value.version !== data.version) switchMode("");
    o.value = data;
    error.value = "";
    if (s.admin && ["PENDING", "ASSIGNED"].includes(data.status)) {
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
      content: action === "review" ? content.value.trim() : reason.value.trim(),
      materials: action === "complete" ? materials.value : [],
    };
    const upload =
      ["complete", "resubmit"].includes(action) && photos.value.length > 0;
    const body = upload ? new FormData() : payload;
    if (upload) {
      body.append("version", payload.version);
      if (action === "resubmit") body.append("content", payload.content);
      else {
        body.append("resultDesc", payload.resultDesc);
        if (materials.value.length)
          body.append(
            "materials",
            new Blob([JSON.stringify(materials.value)], {
              type: "application/json",
            }),
          );
      }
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
    if (action === "review") content.value = "";
    switchMode("");
    materials.value = [];
    if (action === "review") rating.value = 0;
    assignee.value = "";
    o.value = data;
    emit("changed", action);
    toast(
      {
        assign: "已派单",
        reassign: "已改派",
        return: "已退回补充",
        resubmit: "补充材料已提交",
        rework: "已创建返修工单",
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
        <X v-if="s.admin" /><template v-else><ArrowLeft />我的报修</template>
      </button>
      <div v-if="s.admin" class="adjacent">
        <button
          aria-label="上一张工单"
          :disabled="busy || !hasPrevious"
          @click="emit('step', -1)"
        >
          <ChevronUp />
        </button>
        <button
          aria-label="下一张工单"
          :disabled="busy || !hasNext"
          @click="emit('step', 1)"
        >
          <ChevronDown />
        </button>
      </div>
      <small>{{ o?.orderNo }}</small><b v-if="s.admin">工单详情</b>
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
          <MapPin />{{ o.building }} · {{ o.room }}<i />{{ o.category }}
        </div>
        <div class="assetRef" v-if="o.assetCode">
          <RouterLink
            v-if="s.admin"
            :to="{ path: '/admin/assets', query: { code: o.assetCode } }"
            >{{ o.assetName }} · {{ o.assetCode }}　查看档案</RouterLink
          >
          <span v-else>{{ o.assetName }} · {{ o.assetCode }}</span>
        </div>
        <p
          v-if="s.admin && step >= 0 && step < 3 && o.dueAt"
          class="target"
          :class="o.attention"
        >
          {{ o.priority }} · {{ step === 2 ? "完工" : "接单" }}期限
          {{ stamp(o.dueAt) }}
          <strong v-if="o.attention">{{
            o.attention === "overdue" ? "已超时" : "即将超时"
          }}</strong>
        </p>
        <p class="target" v-if="!s.admin && step >= 0 && step < 3">
          {{ o.priority }} ·
          {{
            { P0: "紧急", P1: "较高", P2: "普通", P3: "较低" }[o.priority]
          }}优先级
        </p>
        <OrderProgress v-if="!s.admin" :state="o.status" />
        <div
          class="outcome"
          aria-live="polite"
          v-if="!s.admin || o.result_desc"
        >
          <span
            class="avatar"
            v-if="o.assignee && o.status === 'IN_PROGRESS'"
            >{{ o.assignee[0] }}</span
          >
          <strong v-if="o.result_desc">维修结果</strong>{{ summary }}
        </div>
        <section v-if="o.rating" aria-live="polite" class="reviewResult">
          <h2>维修评价</h2>
          <div class="stars">
            <Star v-for="n in 5" :key="n" :class="{ gold: n <= o.rating }" /><b
              >{{ o.rating }} 分 · {{ ratingText[o.rating] }}</b
            >
          </div>
          <p v-if="o.content">{{ o.content }}</p>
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
          <p class="score" aria-live="polite" v-if="rating">
            {{ rating }} 分 · {{ ratingText[rating] }}
          </p>
          <Textarea
            rows="2"
            v-model="content"
            maxlength="300"
            aria-label="评价内容"
            placeholder="补充评价（选填）"
          />
          <p v-if="error" role="alert" class="error">{{ error }}</p>
          <Button type="submit" class="primary" :disabled="!rating || busy"
            ><Send />提交评价</Button
          >
        </form>
        <p class="description" v-if="o.description !== title(o)">
          {{
            o.description.slice(title(o).length).replace(/^[，。！；,\s]+/, "")
          }}
        </p>
        <div class="relations" v-if="o.parentId || o.childId">
          <RouterLink v-if="o.parentId" :to="s.home + '/' + o.parentId"
            >查看原工单 #{{ o.parentId }}</RouterLink
          >
          <RouterLink v-if="o.childId" :to="s.home + '/' + o.childId"
            >查看返修工单 #{{ o.childId }}</RouterLink
          >
        </div>
        <OrderPhotos :order="o" />
        <section v-if="o.materials?.length">
          <h2>
            材料费 · ¥{{
              o.materials.reduce((sum, m) => sum + Number(m.cost), 0).toFixed(2)
            }}
          </h2>
          <div class="material" v-for="m in o.materials" :key="m.name">
            <span>{{ m.name }} × {{ m.quantity }} {{ m.unit }}</span
            ><span>¥{{ Number(m.cost).toFixed(2) }}</span>
          </div>
        </section>
        <RepairHelp
          v-if="s.admin && mine && o.status === 'IN_PROGRESS'"
          :key="o.id"
          :order="o"
        />
        <div class="detailFields" v-if="s.admin">
          <div>
            报修人<b>{{ o.reporter }}</b>
          </div>
          <div>
            提交时间<b>{{ stamp(o.created_time) }}</b>
          </div>
          <div>
            紧急程度<b
              >{{ o.priority }} ·
              {{
                { P0: "紧急", P1: "较高", P2: "普通", P3: "较低" }[o.priority]
              }}</b
            >
          </div>
          <div v-if="o.assetCode">
            关联设备<RouterLink
              :to="{ path: '/admin/assets', query: { code: o.assetCode } }"
              >{{ o.assetCode }}</RouterLink
            >
          </div>
        </div>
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
        <template v-if="!s.admin">
          <Button
            variant="outline"
            v-if="o.status === 'COMPLETED' && !o.childId && !mode"
            @click="switchMode('rework')"
            :disabled="busy"
            class="mt-4"
            >申请返修</Button
          >
          <form
            class="review"
            v-if="o.status === 'RETURNED' || mode === 'rework'"
            @submit.prevent="act(mode || 'resubmit')"
          >
            <h2>{{ mode ? "申请返修" : "补充报修信息" }}</h2>
            <Textarea
              required
              maxlength="300"
              :minlength="mode ? 5 : 1"
              rows="3"
              v-model="reason"
              :aria-label="mode ? '返修原因' : '补充说明'"
              :placeholder="
                mode
                  ? '描述仍未解决的问题（至少 5 个字）'
                  : '按退回要求补充说明'
              "
            />
            <p class="hint" v-if="mode">
              将创建关联新单，原维修记录和评价保留。
            </p>
            <template v-else-if="o.beforeCount < 5">
              <p class="hint">可再上传 {{ 5 - o.beforeCount }} 张现场照片</p>
              <PhotoPicker
                v-model="photos"
                v-model:working="working"
                :disabled="busy"
                :limit="5 - o.beforeCount"
                compact
              />
            </template>
            <Button
              class="primary"
              type="submit"
              :disabled="
                busy ||
                working ||
                reason.trim().length < (mode ? 5 : 1) ||
                photos.length + o.beforeCount > 5
              "
              >{{ mode ? "提交返修申请" : "重新提交审核" }}</Button
            >
            <button v-if="mode" type="button" @click="switchMode('')">
              取消
            </button>
          </form>
        </template>
        <AlertDialog
          v-if="!s.admin && ['PENDING', 'RETURNED'].includes(o.status)"
        >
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
      <p
        class="error"
        v-if="error && (s.admin || o.rating || o.status !== 'COMPLETED')"
        role="alert"
      >
        {{ error }}
      </p>
      <footer class="completedAction" role="status" v-if="s.admin && moved">
        <span><CheckCheck /> 已完成，已移出{{ moved }}</span>
        <Button v-if="nextAvailable" class="primary" @click="emit('continue')"
          >查看下一单</Button
        >
        <button v-else @click="back">返回列表</button>
      </footer>
      <footer v-if="s.admin && canAct" class="operations">
        <div
          class="altActions"
          v-if="['PENDING', 'ASSIGNED'].includes(o.status)"
        >
          <button v-if="mode" @click="switchMode('')" :disabled="busy">
            取消{{ mode === "return" ? "退回" : "改派" }}
          </button>
          <button
            v-else-if="o.status === 'PENDING'"
            @click="switchMode('return')"
            :disabled="busy"
          >
            退回补充
          </button>
          <button v-else @click="switchMode('reassign')" :disabled="busy">
            改派处理人
          </button>
        </div>
        <form v-if="mode === 'return'" @submit.prevent="act('return')">
          <label
            >退回原因<Textarea
              required
              v-model="reason"
              maxlength="300"
              placeholder="说明需要补充的内容"
          /></label>
          <Button
            type="submit"
            class="primary"
            :disabled="busy || !reason.trim()"
            >确认退回</Button
          >
        </form>
        <form
          v-else-if="o.status === 'PENDING' || mode === 'reassign'"
          @submit.prevent="act(mode || 'assign')"
        >
          <div class="assignHead">
            <b>指派维修人员</b
            ><button type="button" @click="openAssistant('workload')">
              查看负载
            </button>
          </div>
          <label class="assigneePick"
            ><span class="sr-only">指派处理人</span
            ><select v-model="assignee" required>
              <option value="" disabled>请选择维修人员</option>
              <option
                v-for="a in admins.filter((a) => a.id !== o.assignee_id)"
                :key="a.id"
                :value="a.id"
              >
                {{ a.name }}{{ a.id === s.user.id ? "（我）" : "" }}
              </option></select
            ><small v-if="assignee"
              >在手
              {{ admins.find((a) => a.id === assignee)?.active ?? "—" }}
              单</small
            ></label
          >
          <label v-if="mode === 'reassign'"
            >改派原因<Textarea
              required
              maxlength="300"
              v-model="reason"
              placeholder="说明改派原因"
          /></label>
          <Button
            type="submit"
            class="primary"
            :disabled="
              busy || !assignee || (mode === 'reassign' && !reason.trim())
            "
            ><Send />{{ mode ? "确认改派" : "确认派单" }}</Button
          >
        </form>
        <Button
          type="submit"
          class="primary"
          v-else-if="o.status === 'ASSIGNED' && mine"
          :disabled="busy"
          @click="act('accept')"
          ><Check />确认接单</Button
        >
        <form
          v-else-if="o.status === 'IN_PROGRESS' && mine"
          @submit.prevent="act('complete')"
        >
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
          <MaterialPicker v-model="materials" />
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
.assetRef {
  font-size: 13px;
  margin-top: 6px;
  color: var(--pine);
}
.assetRef a {
  text-decoration: underline;
  text-underline-offset: 3px;
}
.altActions,
.relations,
.material {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin: 8px 0;
  font-size: 13px;
}
.altActions {
  margin: 0 0 10px;
}
.altActions button,
.relations a {
  color: var(--pine);
  text-decoration: underline;
  text-underline-offset: 3px;
}
.hint {
  font-size: 13px;
  color: var(--muted-foreground);
  margin-top: 8px;
}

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
.review .score {
  margin: -5px 0 10px;
  font-weight: 600;
  font-size: 14px;
  color: var(--pine);
}
.reviewResult p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.completedAction,
.completedAction span {
  display: flex;
  align-items: center;
  gap: 7px;
}
.completedAction {
  flex-wrap: wrap;
  justify-content: space-between;
  padding: 14px 18px;
  border-top: 1px solid var(--rule);
  font-size: 14px;
  color: var(--pine);
}
.completedAction .primary {
  padding-inline: 12px;
  width: auto;
}
.completedAction svg {
  width: 17px;
}
@media (max-width: 760px) {
  .detailBody > .review {
    margin-top: 14px;
  }
  .review h2 {
    margin-bottom: 6px;
  }
  .review .primary {
    margin-top: 10px;
  }
  .review textarea {
    min-height: 54px;
    height: 62px;
  }
}
</style>
