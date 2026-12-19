<script setup>
import { ref, computed, onMounted, watch } from "vue";
import { Plus, RefreshCw } from "lucide-vue-next";
import { api, message, stamp, toast } from "./shared";
import { Button } from "@/components/ui/button";
import "./admin.css";
import { useRoute } from "vue-router";
const route = useRoute();
const data = ref({ items: [], records: [], total: 0 }),
  page = ref(1),
  mode = ref(""),
  form = ref({}),
  busy = ref(false),
  error = ref(""),
  query = ref(String(route.query.q || "")),
  low = ref(false);
const warning = (m) => m.enabled && m.stock <= m.threshold;
const rows = computed(() =>
  data.value.items.filter(
    (m) => m.name.includes(query.value.trim()) && (!low.value || warning(m)),
  ),
);
const sum = (key) =>
  data.value.items.reduce((total, m) => total + Number(m[key]), 0);
const money = (v) => Number(v).toFixed(2);
async function load(p = 1) {
  error.value = "";
  busy.value = true;
  try {
    data.value = (await api.get("/admin/stock", { params: { page: p } })).data;
    page.value = p;
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
function open(action, item = {}) {
  error.value = "";
  mode.value = action;
  form.value = {
    name: "",
    unit: "",
    price: 0,
    threshold: 5,
    quantity: 1,
    ...item,
    enabled: item.id ? !!item.enabled : true,
  };
  if (action) window.scrollTo({ top: 0, behavior: "smooth" });
}
async function save() {
  if (busy.value) return;
  busy.value = true;
  const { id, name, unit, price, threshold, enabled, quantity } = form.value;
  try {
    const url = "/admin/materials";
    if (mode.value === "receive")
      await api.post(url + "/" + id + "/receive", null, {
        params: { quantity },
      });
    else if (id) await api.put(url + "/" + id, { price, threshold, enabled });
    else await api.post(url, { name, unit, price, threshold });
    toast(mode.value === "receive" ? "采购入库成功" : "物资已保存");
    open("");
    query.value = "";
    low.value = false;
    await load();
  } catch (e) {
    error.value = message(e);
  } finally {
    busy.value = false;
  }
}
watch(
  () => route.query.q,
  (q) => {
    query.value = String(q || "");
    low.value = false;
  },
);
onMounted(() => load());
</script>
<template>
  <main class="management">
    <div class="heading">
      <h1>物资库存</h1>
      <div class="line">
        <button aria-label="刷新库存" @click="load()" :disabled="busy">
          <RefreshCw />
        </button>
        <Button class="primary" @click="open('new')"><Plus />新增物资</Button>
      </div>
    </div>
    <div class="totals">
      <div>
        <small>物资种类</small><strong>{{ data.items.length }}</strong>
      </div>
      <div>
        <small>达到预警线</small
        ><strong :class="{ warn: data.items.some(warning) }">{{
          data.items.filter(warning).length
        }}</strong>
      </div>
      <div>
        <small>累计领用数量</small><strong>{{ sum("used") }}</strong>
      </div>
      <div>
        <small>累计维修材料费</small><strong>¥{{ money(sum("cost")) }}</strong>
      </div>
    </div>
    <form class="line formRow" v-if="mode" @submit.prevent="save">
      <template v-if="mode === 'new'">
        <label
          >物资名称<input
            required
            maxlength="40"
            v-model.trim="form.name"
            placeholder="例如，排水软管"
        /></label>
        <label
          >单位<input
            required
            maxlength="8"
            v-model.trim="form.unit"
            placeholder="根"
        /></label>
      </template>
      <strong v-else
        >{{ form.name }} · 现存 {{ form.stock }} {{ form.unit }}</strong
      >
      <label v-if="mode === 'receive'"
        >入库数量<input
          required
          type="number"
          min="1"
          max="1000000"
          v-model.number="form.quantity"
      /></label>
      <template v-else>
        <label
          >单价（元）<input
            required
            type="number"
            min="0"
            max="99999999.99"
            step=".01"
            v-model.number="form.price"
        /></label>
        <label
          >库存预警线<input
            required
            type="number"
            min="0"
            max="1000000"
            v-model.number="form.threshold"
        /></label>
        <label v-if="form.id"
          >领用状态<select v-model="form.enabled">
            <option :value="true">启用</option>
            <option :value="false">停用</option>
          </select></label
        >
      </template>
      <Button class="primary" type="submit" :disabled="busy">{{
        mode === "receive" ? "确认入库" : "保存物资"
      }}</Button>
      <button type="button" @click="open('')" :disabled="busy">取消</button>
    </form>
    <p class="error" role="alert" v-if="error">{{ error }}</p>
    <h2>库存明细</h2>
    <div class="line">
      <input
        type="search"
        placeholder="搜索物资名称"
        aria-label="搜索物资名称"
        v-model="query"
      />
      <label class="line"
        ><input type="checkbox" v-model="low" />只看低库存</label
      ><small>库存小于或等于预警线时提醒</small>
    </div>
    <div class="scrollTable">
      <table aria-label="库存明细">
        <thead>
          <tr>
            <th>物资名称</th>
            <th>可用库存</th>
            <th>预警线</th>
            <th class="money">单价（元）</th>
            <th>累计领用</th>
            <th class="money">材料费（元）</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="m in rows" :key="m.id">
            <td>
              {{ m.name }} <small>#{{ m.id }}</small>
            </td>
            <td :class="{ warn: warning(m) }">
              {{ m.stock }} {{ m.unit }}
              {{ warning(m) ? "· 低库存" : !m.enabled ? "· 停用" : "" }}
            </td>
            <td>{{ m.threshold }}</td>
            <td class="money">{{ money(m.price) }}</td>
            <td>{{ m.used }}</td>
            <td class="money">{{ money(m.cost) }}</td>
            <td>
              <div class="line">
                <button
                  :disabled="!m.enabled || busy"
                  @click="open('receive', m)"
                >
                  采购入库</button
                ><button @click="open('edit', m)">编辑</button>
              </div>
            </td>
          </tr>
          <tr v-if="!rows.length">
            <td colspan="7" class="emptyLine">
              {{ busy ? "正在加载…" : "没有匹配的物资" }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <h2>出入库流水 <small>按发生时的单价结算</small></h2>
    <div class="scrollTable">
      <table aria-label="出入库流水">
        <thead>
          <tr>
            <th>时间</th>
            <th>物资</th>
            <th>业务</th>
            <th>变动</th>
            <th>结存</th>
            <th class="money">金额（元）</th>
            <th>经办人</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in data.records" :key="r.id">
            <td>{{ stamp(r.created_at) }}</td>
            <td>{{ r.name }}</td>
            <td>
              <RouterLink v-if="r.order_id" :to="'/admin/orders/' + r.order_id"
                >工单 #{{ r.order_id }}</RouterLink
              ><template v-else>采购入库</template>
            </td>
            <td>{{ r.delta > 0 ? "+" : "" }}{{ r.delta }} {{ r.unit }}</td>
            <td>{{ r.balance }}</td>
            <td class="money">{{ money(Math.abs(r.delta) * r.price) }}</td>
            <td>{{ r.operatorName }}</td>
          </tr>
          <tr v-if="!data.records.length">
            <td colspan="7" class="emptyLine">
              采购入库或完工领用后，这里会显示库存变动。
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <div class="line pager" v-if="data.total > 20">
      <button :disabled="page <= 1 || busy" @click="load(page - 1)">
        上一页</button
      >{{ page }} / {{ Math.ceil(data.total / 20)
      }}<button
        :disabled="page * 20 >= data.total || busy"
        @click="load(page + 1)"
      >
        下一页
      </button>
    </div>
  </main>
</template>
<style scoped>
.totals {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  border-block: 1px solid var(--rule);
  padding: 18px 0;
  gap: 16px;
}
.totals strong {
  display: block;
  font-size: 21px;
  margin-top: 4px;
  font-weight: 550;
  overflow-wrap: anywhere;
}
@media (max-width: 760px) {
  .totals {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
