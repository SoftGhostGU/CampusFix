<script setup>
import { ref, computed, onUnmounted } from "vue";
import {
  MessagesSquare,
  ArrowUp,
  LoaderCircle,
  X,
  ArrowUpRight,
  Check,
} from "lucide-vue-next";
import { api, labels, message, toast } from "./shared";
const emit = defineEmits(["assigned"]);
const dialog = ref(),
  box = ref(),
  input = ref(""),
  answer = ref(),
  error = ref(""),
  busy = ref(false),
  sending = ref(false);
const chosen = ref([]),
  question = ref(""),
  confirmed = ref(0),
  expired = ref(false);
const brief = ref(""),
  summarizing = ref(false);
let summaryRequest, expiry;
async function summarize() {
  const controller = new AbortController();
  summaryRequest = controller;
  summarizing.value = true;
  brief.value = "";
  try {
    const { data } = await api.post("/ai/admin/brief", null, {
      params: { period: answer.value.scope.period },
      adapter: "fetch",
      responseType: "stream",
      timeout: 50000,
      signal: controller.signal,
    });
    const stream = data.pipeThrough(new TextDecoderStream()).getReader();
    let buffer = "";
    while (true) {
      const { done, value } = await stream.read();
      if (done || controller.signal.aborted) break;
      const lines = (buffer + value).split("\n");
      buffer = lines.pop();
      for (const line of lines) {
        if (!line.startsWith("data:")) continue;
        const chunk = JSON.parse(line.slice(5));
        if (chunk.error) brief.value = chunk.error;
        else brief.value += chunk.text;
      }
    }
    if (!controller.signal.aborted && !brief.value)
      brief.value = "暂无解读，请以表格为准";
  } catch {
    if (!controller.signal.aborted)
      brief.value = "暂时无法生成解读，请以表格为准。";
  } finally {
    if (summaryRequest === controller) summarizing.value = false;
  }
}
function stopBrief() {
  summaryRequest?.abort();
  summarizing.value = false;
  brief.value = "";
}
onUnmounted(stopBrief);
onUnmounted(() => clearTimeout(expiry));
const commands = {
  suggest: "推荐派单方案",
  risk: "超时风险",
  workload: "人员负载",
  week: "近 7 天统计",
  pending: "待派单清单",
};
const periods = { today: "今天提交", all: "全部日期", week: "近 7 天提交" };
const scope = computed(() => {
  const s = answer.value.scope;
  return [
    periods[s.period],
    s.category !== "全部" && s.category,
    s.priority !== "ALL" && s.priority,
    s.building !== "全部" && s.building,
    labels[s.status] || (s.status === "ACTIVE" ? "未完结" : ""),
    s.risk && "超时风险",
  ]
    .filter(Boolean)
    .join(" · ");
});
const plan = computed(() => answer.value?.plan);
async function query(preset) {
  if (busy.value || sending.value) return;
  const text = input.value.trim();
  if (!text && !preset) return;
  stopBrief();
  busy.value = true;
  error.value = "";
  chosen.value = [];
  confirmed.value = 0;
  expired.value = false;
  answer.value = null;
  question.value = commands[preset] || text;
  clearTimeout(expiry);
  try {
    const { data } = await api.post(
      "/ai/admin/query",
      { question: preset ? "" : text, preset },
      { timeout: 55000 },
    );
    answer.value = data;
    if (data.plan) {
      chosen.value = data.plan.items.map((i) => i.job.id);
      expiry = setTimeout(
        () => (expired.value = true),
        Math.max(0, Date.parse(data.plan.expiry) - Date.now()),
      );
    }
    if (!preset) input.value = "";
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
async function confirmPlan() {
  if (!chosen.value.length || sending.value || expired.value) return;
  sending.value = true;
  error.value = "";
  try {
    const { data } = await api.post("/ai/admin/confirm", {
      token: plan.value.token,
      ids: chosen.value,
    });
    confirmed.value = data.assigned;
    toast("已派发 " + data.assigned + " 张工单");
    emit("assigned");
  } catch (e) {
    error.value =
      e.response?.status === 409
        ? "方案已过期或工单状态已变化，本次未执行。请重新生成方案。"
        : message(e);
    expired.value = true;
  } finally {
    sending.value = false;
  }
}
function open() {
  dialog.value.showModal();
  if (window.innerWidth > 650) box.value.focus();
}
</script>
<template>
  <button
    type="button"
    class="assistLink launch"
    @click="open"
    aria-label="智能调度"
  >
    <MessagesSquare /><span>智能调度</span>
  </button>
  <Teleport to="body">
    <dialog
      class="dispatcher"
      ref="dialog"
      @close="stopBrief"
      aria-label="智能调度面板"
      @click.self="dialog.close()"
    >
      <div class="inner">
        <header>
          <MessagesSquare :size="19" />
          <h2>智能调度</h2>
          <button aria-label="关闭调度助手" @click="dialog.close()">
            <X />
          </button>
        </header>
        <div class="response" aria-live="polite">
          <div class="intro" v-if="!question">
            <h3>今天的工单怎么安排？</h3>
            <p>
              查询待处理工单、比较维修人员负载，或生成派单清单。只有确认后才会派单。
            </p>
            <button
              @click="
                input = '把今天紧急的水暖工单分配给负载最低的师傅';
                box.focus();
              "
            >
              把今天紧急的水暖工单分配给负载最低的师傅<ArrowUpRight />
            </button>
            <button
              @click="
                input = '最近七天各类报修有多少？';
                box.focus();
              "
            >
              最近七天各类报修有多少？<ArrowUpRight />
            </button>
          </div>
          <div class="question" v-else>{{ question }}</div>
          <p v-if="busy" class="working">
            <LoaderCircle class="spin" />正在核对工单和人员负载…
          </p>
          <template v-if="answer">
            <small
              >{{ answer.source }} ·
              {{
                answer.scope.tool === "workload" ? "当前负载及历史表现" : scope
              }}</small
            >
            <template v-if="answer.workers">
              <h3>{{ plan ? "分配前的人员负载" : "维修人员负载" }}</h3>
              <table>
                <thead>
                  <tr>
                    <th>处理人</th>
                    <th>未完成</th>
                    <th>已完成</th>
                    <th>平均用时</th>
                    <th>均分</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="w in answer.workers" :key="w.id">
                    <td>{{ w.name }}</td>
                    <td>{{ w.active }}</td>
                    <td>{{ w.completed }}</td>
                    <td>{{ w.hours == null ? "—" : w.hours + " h" }}</td>
                    <td>{{ w.rating ?? "—" }}</td>
                  </tr>
                </tbody>
              </table>
            </template>
            <template v-if="answer.stats">
              <h3>
                共收到
                {{ answer.stats.reduce((n, row) => n + row.total, 0) }} 张报修单
              </h3>
              <table>
                <thead>
                  <tr>
                    <th>类型</th>
                    <th>总计</th>
                    <th>待派单</th>
                    <th>已完成</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="r in answer.stats" :key="r.category">
                    <td>{{ r.category }}</td>
                    <td>{{ r.total }}</td>
                    <td>{{ r.pending }}</td>
                    <td>{{ r.completed }}</td>
                  </tr>
                </tbody>
              </table>
              <button
                v-if="answer.stats.length"
                class="assistLink"
                @click="summarize"
                :disabled="summarizing"
              >
                {{ summarizing ? "解读中…" : "AI 解读统计" }}
              </button>
              <p v-if="brief">{{ brief }}</p>
            </template>
            <template v-if="answer.jobs">
              <h3>
                {{
                  answer.jobs.length
                    ? "列出 " + answer.jobs.length + " 张工单"
                    : "该范围内没有匹配的工单"
                }}
              </h3>
              <a
                class="job"
                v-for="job in answer.jobs"
                :key="job.id"
                :href="'/admin/orders/' + job.id"
                target="_blank"
                rel="noopener"
              >
                <strong>{{ job.title }} <ArrowUpRight /></strong>
                <small>{{ job.number }} · {{ job.location }}</small>
                <span
                  >{{ job.priority }} · {{ labels[job.status] }}
                  {{
                    job.attention === "overdue"
                      ? "已超时"
                      : job.attention
                        ? "即将超时"
                        : ""
                  }}</span
                ></a
              >
            </template>
            <template v-if="plan">
              <div class="reviewHead">
                <h3>派单清单 · {{ plan.items.length }} 张</h3>
                <button
                  class="assistLink"
                  v-if="!confirmed && !expired"
                  :disabled="sending"
                  @click="
                    chosen =
                      chosen.length === plan.items.length
                        ? []
                        : plan.items.map((i) => i.job.id)
                  "
                >
                  {{
                    chosen.length === plan.items.length ? "取消全选" : "全选"
                  }}
                </button>
              </div>
              <p>
                按紧急程度和接单期限排序，逐单分给负载最少的师傅。同负载优先考虑同类完工经验。取消勾选不会重新分配。
              </p>
              <label class="job" v-for="i in plan.items" :key="i.job.id">
                <input
                  type="checkbox"
                  v-model="chosen"
                  :value="i.job.id"
                  :disabled="sending || expired || !!confirmed"
                />
                <span
                  ><strong>{{ i.job.title }}</strong>
                  <small
                    >{{ i.job.number }} · {{ i.job.location }} ·
                    {{ i.job.priority }} {{ i.job.category }}</small
                  >
                  <b>{{ i.worker.name }}</b>
                  <small
                    >预计分配前 {{ i.load }} 单在手 · 同类已完成
                    {{ i.similar }} 单</small
                  >
                </span></label
              >
            </template>
            <small v-if="answer.more"
              >仅列出前 20 张，请缩小范围或处理后重新查询。</small
            >
          </template>
        </div>
        <footer>
          <p role="alert" class="error" v-if="error">{{ error }}</p>
          <div class="approve" v-if="plan">
            <strong v-if="confirmed"
              ><Check />已派发 {{ confirmed }} 张工单</strong
            >
            <small v-else-if="expired">请重新生成清单</small>
            <template v-else
              ><small>方案 5 分钟内有效</small>
              <button
                class="primary"
                :disabled="!chosen.length || sending"
                @click="confirmPlan"
              >
                {{ sending ? "派单中…" : "确认派单（" + chosen.length + "）" }}
              </button></template
            >
          </div>
          <div class="quick">
            <button
              v-for="(title, k) in commands"
              :key="k"
              :disabled="busy || sending"
              @click="query(k)"
            >
              {{ title }}
            </button>
          </div>
          <form @submit.prevent="query('')">
            <textarea
              ref="box"
              v-model="input"
              maxlength="240"
              aria-label="调度问题"
              rows="2"
              :disabled="busy || sending"
              placeholder="输入问题或派单要求…"
              @keydown.enter.exact="
                (e) => {
                  if (!e.isComposing) {
                    e.preventDefault();
                    query('');
                  }
                }
              "
            ></textarea>
            <button
              aria-label="发送调度问题"
              :disabled="!input.trim() || busy || sending"
            >
              <ArrowUp />
            </button>
          </form>
          <small>自然语言由 ChatECNU 解析，请核对筛选条件与清单。</small>
        </footer>
      </div>
    </dialog>
  </Teleport>
</template>
<style scoped>
.launch {
  border: 1px solid var(--rule);
  padding: 5px 10px;
  border-radius: 6px;
  background: var(--paper);
}
.dispatcher {
  position: fixed;
  margin: 0 0 0 auto;
  width: min(478px, 100vw);
  height: 100dvh;
  max-height: 100dvh;
  max-width: 100vw;
  border: 0;
  padding: 0;
  color: var(--foreground);
  background: var(--card);
  box-shadow: -12px 0 42px #112a2015;
  font-size: 14px;
}
.dispatcher::backdrop {
  background: rgb(19 34 28 / 0.24);
}
.inner {
  display: flex;
  flex-direction: column;
  height: 100%;
}
.reviewHead {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}
header,
.approve,
.approve strong,
.working {
  display: flex;
  align-items: center;
  gap: 10px;
}
header {
  padding: 16px 22px;
  border-bottom: 1px solid var(--rule);
  color: var(--pine);
}
header h2 {
  font-size: 16px;
  margin: 0;
}
header button {
  margin-left: auto;
  width: 32px;
  height: 32px;
}
.response {
  flex: 1;
  overflow: auto;
  padding: 20px 24px;
  overscroll-behavior: contain;
  overflow-wrap: anywhere;
}
h3 {
  font-size: 16px;
  margin: 22px 0 10px;
  font-weight: 600;
}
p {
  font-size: 13px;
  color: var(--muted-foreground);
  line-height: 1.8;
  margin-bottom: 12px;
}
.intro h3 {
  font-size: 20px;
  margin-top: 6vh;
}
.intro p {
  margin-bottom: 22px;
}
.intro button {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  text-align: left;
  font-size: 14px;
  border-top: 1px solid var(--rule);
  width: 100%;
  padding: 14px 0;
}
.intro button:hover,
.quick button:hover,
.job:hover {
  color: var(--pine);
  background: var(--accent);
}
.intro svg,
.job svg {
  width: 15px;
  height: 15px;
  flex: none;
}
.question {
  background: var(--accent);
  color: var(--accent-foreground);
  width: fit-content;
  max-width: 90%;
  margin: 0 0 20px auto;
  padding: 10px 14px;
  border-radius: 10px 10px 2px 10px;
}
table {
  width: 100%;
  font-size: 13px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}
th,
td {
  padding: 9px 4px;
  border-bottom: 1px solid var(--rule);
  font-weight: 400;
}
th {
  background: var(--accent);
  font-size: 12px;
}
tr > :first-child {
  text-align: left;
}
.job {
  display: flex;
  margin: 0;
  flex-direction: column;
  align-items: start;
  gap: 6px;
  border-bottom: 1px solid var(--rule);
  padding: 13px 4px;
  font-size: 13px;
  line-height: 1.7;
  font-weight: 400;
  cursor: pointer;
}
label.job {
  flex-direction: row;
  gap: 12px;
}
.job strong,
.job small {
  display: block;
}
.job svg {
  display: inline;
}
.job input {
  width: 16px;
  height: 16px;
  accent-color: var(--pine);
  margin-top: 4px;
  flex: none;
}
.job b {
  color: var(--pine);
}
small {
  font-size: 12px;
  color: var(--muted-foreground);
}
footer {
  border-top: 1px solid var(--rule);
  padding: 12px 22px 18px;
  max-height: 48dvh;
  overflow: auto;
}
footer .error {
  color: var(--destructive);
}
.approve {
  justify-content: space-between;
  margin-bottom: 14px;
  color: var(--pine);
}
.approve button {
  font-size: 13px;
  width: auto;
  min-height: 36px;
  padding: 0 15px;
}
.quick {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
  padding: 1px 0 8px;
}
.quick button {
  padding: 5px 8px;
  font-size: 12px;
  border-radius: 6px;
  border: 1px solid var(--rule);
  flex: none;
}
form {
  position: relative;
  margin-bottom: 7px;
}
form textarea {
  resize: none;
  width: 100%;
  font-size: 14px;
  padding: 11px 48px 11px 12px;
  display: block;
}
form button {
  position: absolute;
  bottom: 10px;
  right: 10px;
  border-radius: 50%;
  background: var(--primary);
  color: var(--primary-foreground);
  width: 30px;
  height: 30px;
}
@media (max-width: 620px) {
  .launch span {
    display: none;
  }
  .launch {
    padding: 6px;
  }
  .response,
  footer {
    padding-inline: 16px;
  }
  .quick button {
    font-size: 12px;
    padding: 5px 6px;
  }
}
</style>
