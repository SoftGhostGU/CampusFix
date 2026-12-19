<script setup>
import { campuses, compareLocations } from "./campus";
import { ref, onMounted, computed } from "vue";
import { api, useSession, stamp, message, toast } from "./shared";
import { Button } from "@/components/ui/button";
import "./admin.css";
const campus = ref(campuses[0]);
const tabs = {
  dictionary: "基础字典",
  rules: "维修时限",
  staff: "维修人员",
  audit: "操作审计",
};
const s = useSession(),
  tab = ref("dictionary"),
  settings = ref({ entries: [], rules: [], staff: [] }),
  audit = ref({ items: [], total: 0 }),
  busy = ref(false),
  error = ref(""),
  labels = ref({}),
  query = ref(""),
  page = ref(1);
const lookup = ref("");
const directory = computed(() => {
  const term = lookup.value.toLowerCase();
  const result = { building: [], category: [] };
  for (const entry of settings.value.entries) {
    if (entry.kind === "category") result.category.push(entry);
    if (entry.kind === "building") {
      const alias = s.options.buildingAliases?.[entry.label];
      const display = entry.label + (alias ? "（" + alias + "）" : "");
      if ((display + (entry.building_group || "")).toLowerCase().includes(term))
        result.building.push({ ...entry, label: display });
    }
  }
  result.building.sort((a, b) => compareLocations(a.label, b.label));
  return result;
});
async function load(p = 1) {
  error.value = "";
  busy.value = true;
  try {
    if (tab.value === "audit") {
      audit.value = (
        await api.get("/admin/audit", { params: { q: query.value, page: p } })
      ).data;
      page.value = p;
    } else settings.value = (await api.get("/admin/settings")).data;
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
async function save(path, params, kind) {
  if (busy.value) return;
  busy.value = true;
  try {
    await api.request({
      url: "/admin/" + path,
      method: kind ? "post" : "put",
      params,
    });
    if (kind) labels.value[kind] = "";
    if (kind === "building") lookup.value = "";
    toast("配置已保存");
    s.options = (await api.get("/options")).data;
    await load();
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
function toggle(kind, item) {
  save("settings/" + kind + "/" + item.id, { enabled: !item.enabled });
}
onMounted(() => load());
</script>
<template>
  <main class="management">
    <div class="heading">
      <h1>系统管理</h1>
      <div class="line">
        <a href="/api/swagger-ui.html" target="_blank" rel="noopener"
          >接口文档</a
        ><a href="/api/ops/health" target="_blank" rel="noopener">服务健康</a>
      </div>
    </div>
    <nav class="tabs">
      <button
        v-for="(name, key) in tabs"
        :key="key"
        :aria-pressed="tab === key"
        :disabled="busy"
        @click="
          tab = key;
          load();
        "
      >
        {{ name }}
      </button>
    </nav>
    <p role="alert" class="error" v-if="error">
      {{ error }} <button @click="load()">刷新</button>
    </p>
    <div v-if="tab === 'dictionary'" class="dictionaries">
      <section
        v-for="(name, kind) in { building: '楼栋', category: '故障类型' }"
        :key="kind"
      >
        <h2>{{ name }}</h2>
        <form
          class="line"
          @submit.prevent="
            save(
              'settings/' + kind,
              {
                label:
                  kind === 'building'
                    ? campus.slice(0, 2) + '·' + labels[kind]
                    : labels[kind],
              },
              kind,
            )
          "
        >
          <select
            v-if="kind === 'building'"
            v-model="campus"
            aria-label="新增地点所属校区"
          >
            <option v-for="name in campuses" :key="name">{{ name }}</option>
          </select>
          <input
            required
            v-model.trim="labels[kind]"
            :aria-label="'新增' + name"
            :placeholder="'输入新' + name + '名称'"
            :maxlength="kind === 'building' ? 29 : 20"
          />
          <Button type="submit" class="primary" :disabled="busy"
            >新增{{ name }}</Button
          >
        </form>
        <div v-if="kind === 'building'" class="line directoryLookup">
          <input
            type="search"
            v-model.trim="lookup"
            placeholder="按校区、分组、楼名或别名查找"
            aria-label="查找楼栋"
          />
          <span class="hint" aria-live="polite"
            >{{ directory.building.length }} 处</span
          >
        </div>
        <div class="scrollTable">
          <table :aria-label="name">
            <thead>
              <tr>
                <th>名称</th>
                <th>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="e in directory[kind]" :key="e.id">
                <td>{{ e.label }}</td>
                <td>{{ e.enabled ? "可报修" : "已停用" }}</td>
                <td>
                  <button :disabled="busy" @click="toggle(kind, e)">
                    {{ e.enabled ? "停用" : "启用" }}
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
      <p class="hint">
        停用后，新报修不再提供该项。历史工单仍可按原名称查询和统计。
      </p>
    </div>
    <section v-else-if="tab === 'rules'">
      <h2>优先级与时限</h2>
      <p class="hint">
        从提交时刻起计算，仅对保存后创建的工单生效。剩余时间不超过 20% 时预警。
      </p>
      <div class="scrollTable">
        <table>
          <thead>
            <tr>
              <th>优先级</th>
              <th>接单期限（分钟）</th>
              <th>完工期限（分钟）</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in settings.rules" :key="r.priority">
              <td>
                {{ r.priority }} ·
                {{
                  { P0: "紧急", P1: "较高", P2: "普通", P3: "较低" }[r.priority]
                }}
              </td>
              <td>
                <input
                  type="number"
                  min="1"
                  max="525600"
                  required
                  :form="r.priority"
                  v-model.number="r.response_minutes"
                  :aria-label="r.priority + '接单分钟'"
                />
              </td>
              <td>
                <input
                  type="number"
                  :min="r.response_minutes"
                  max="525600"
                  required
                  :form="r.priority"
                  v-model.number="r.completion_minutes"
                  :aria-label="r.priority + '完工分钟'"
                />
              </td>
              <td>
                <form
                  :id="r.priority"
                  @submit.prevent="
                    save('rules/' + r.priority, {
                      response: r.response_minutes,
                      completion: r.completion_minutes,
                    })
                  "
                >
                  <button :disabled="busy">保存</button>
                </form>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
    <section v-else-if="tab === 'staff'">
      <h2>维修人员</h2>
      <p class="hint">
        暂停后不参与人工派单与智能调度，仍可处理已有工单。至少保留一名可派单人员。
      </p>
      <div class="scrollTable">
        <table>
          <thead>
            <tr>
              <th>处理人</th>
              <th>派单状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="u in settings.staff" :key="u.id">
              <td>
                {{ u.name }} <small>#{{ u.id }}</small>
              </td>
              <td>{{ u.enabled ? "可派单" : "已暂停" }}</td>
              <td>
                <button :disabled="busy" @click="toggle('staff', u)">
                  {{ u.enabled ? "暂停派单" : "恢复派单" }}
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
    <section v-else>
      <h2>操作审计</h2>
      <form class="line" @submit.prevent="load()">
        <input
          type="search"
          maxlength="64"
          v-model="query"
          placeholder="操作人、操作、编号或结果"
          aria-label="搜索日志"
        /><Button type="submit" class="primary" :disabled="busy">查询</Button
        ><small>共 {{ audit.total }} 条记录</small>
      </form>
      <div class="scrollTable">
        <table aria-label="操作审计">
          <thead>
            <tr>
              <th>时间</th>
              <th>操作人</th>
              <th>模块</th>
              <th>操作</th>
              <th>对象</th>
              <th>结果</th>
              <th>耗时</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="a in audit.items" :key="a.id">
              <td>{{ stamp(a.created_at) }}</td>
              <td>
                {{ a.name }} <small>{{ a.username }}</small>
              </td>
              <td>{{ a.module }}</td>
              <td>{{ a.action }}</td>
              <td>{{ a.target || "—" }}</td>
              <td :class="{ warn: a.outcome !== '成功' }">{{ a.outcome }}</td>
              <td>{{ a.duration_ms }} ms</td>
            </tr>
            <tr v-if="!audit.items.length">
              <td class="emptyLine" colspan="7">暂无匹配的操作记录</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div class="line pager" v-if="audit.total > 20">
        <button :disabled="page <= 1 || busy" @click="load(page - 1)">
          上一页</button
        >{{ page }} / {{ Math.ceil(audit.total / 20)
        }}<button
          :disabled="page * 20 >= audit.total || busy"
          @click="load(page + 1)"
        >
          下一页
        </button>
      </div>
    </section>
  </main>
</template>
<style scoped>
.dictionaries {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}
.dictionaries .scrollTable {
  max-height: min(58vh, 620px);
}
.dictionaries th {
  position: sticky;
  top: 0;
  background: var(--sidebar);
}
.directoryLookup {
  margin-top: 12px;
}
.dictionaries .hint {
  grid-column: 1/-1;
}
.dictionaries input {
  flex: 1;
}
.dictionaries td:first-child {
  white-space: normal;
  overflow-wrap: anywhere;
}
@media (max-width: 960px) {
  .dictionaries {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
