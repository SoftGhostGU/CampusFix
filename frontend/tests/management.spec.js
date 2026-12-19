import { test, expect } from "@playwright/test";
import { readFileSync } from "node:fs";

const photo = "../database/fixtures/sink.jpg";
async function login(browser, username) {
  const p = await browser.newPage();
  await p.goto("/login");
  await p.locator("#username").fill(username);
  await p.locator("#password").fill("CampusFix2026");
  await p.locator("form .primary").click();
  await expect(p.locator(".queue")).toBeVisible();
  return p;
}
async function get(p, path) {
  const res = await p.request.get("/api/" + path);
  expect(res.ok()).toBeTruthy();
  return res.json();
}
async function send(p, path, options) {
  const { headerName, token } = await get(p, "auth/csrf");
  return p.request.post("/api/" + path, {
    ...options,
    headers: { [headerName]: token },
  });
}
async function create(p, peer = "") {
  const { headerName, token } = await get(p, "auth/csrf");
  const res = await p.request.post(peer + "/api/repair_orders", {
    headers: { [headerName]: token },
    multipart: {
      requestId: crypto.randomUUID(),
      category: "水暖",
      building: "闵行·第四教学楼",
      room: "502",
      description: "洗手池接头破损，管道漏水",
      image: {
        name: "sink.jpg",
        mimeType: "image/jpeg",
        buffer: readFileSync(photo),
      },
    },
  });
  expect(res.status()).toBe(201);
  return res.json();
}
const change = (p, id, action, version, fields = {}) =>
  send(p, "repair_orders/" + id + "/" + action, {
    data: { version, ...fields },
  });
async function working(student, admin, id) {
  const o = await create(student);
  expect(
    (await change(admin, o.id, "assign", 0, { assigneeId: id })).status(),
  ).toBe(200);
  expect((await change(admin, o.id, "accept", 1)).status()).toBe(200);
  return o.id;
}
test("并发派单只允许一个版本成功，同一份库存只扣一次", async ({ browser }) => {
  const [s, a, b] = await Promise.all(
    ["student01", "admin01", "admin02"].map((u) => login(browser, u)),
  );
  const o = await create(s);
  const results = await Promise.all([
    change(a, o.id, "assign", 0, { assigneeId: 3 }),
    change(b, o.id, "assign", 0, { assigneeId: 4 }),
  ]);
  expect(results.map((r) => r.status()).sort()).toEqual([200, 409]);
  const detail = await get(a, "repair_orders/" + o.id);
  expect(detail.version).toBe(1);
  expect(detail.logs.filter((l) => l.action === "assign")).toHaveLength(1);
  const name = "并发测试件" + Date.now();
  expect(
    (
      await send(a, "admin/materials", {
        data: { name, unit: "件", price: 12.5, threshold: 1 },
      })
    ).ok(),
  ).toBeTruthy();
  const stock = async () =>
    (await get(a, "admin/stock")).items.find((m) => m.name === name);
  const m = await stock();
  expect(
    (await send(a, "admin/materials/" + m.id + "/receive?quantity=1", {})).ok(),
  ).toBeTruthy();
  const ids = await Promise.all([working(s, a, 3), working(s, b, 4)]);
  const completed = await Promise.all(
    [a, b].map((p, i) =>
      change(p, ids[i], "complete", 2, {
        resultDesc: "已经修好并测试",
        materials: [{ materialId: m.id, quantity: 1 }],
      }),
    ),
  );
  expect(completed.map((r) => r.status()).sort()).toEqual([200, 409]);
  expect(await stock()).toMatchObject({ stock: 0, used: 1, cost: 12.5 });
  const loser = ids[completed.findIndex((r) => r.status() === 409)];
  expect(await get(a, "repair_orders/" + loser)).toMatchObject({
    status: "IN_PROGRESS",
    version: 2,
    materials: [],
  });
  console.log("并发派单 #" + o.id, "200 / 409，库存竞争回滚 #" + loser);
  await Promise.all([a.close(), b.close(), s.close()]);
});
test("退回补充、改派、领用失败回滚、带图完工、返修与审计", async ({
  browser,
}) => {
  const [s, a, b] = await Promise.all(
    ["student01", "admin01", "admin02"].map((u) => login(browser, u)),
  );
  const { id } = await create(s),
    path = "repair_orders/" + id;
  expect((await s.request.get("/api/admin/stock")).status()).toBe(403);
  expect((await s.request.get("/api/admin/audit")).status()).toBe(403);
  expect((await change(s, id, "return", 0, { content: "越权" })).status()).toBe(
    403,
  );
  await a.goto("/admin/orders/" + id);
  await s.goto("/my/orders/" + id);
  const d = a.locator(".drawer");
  for (let i = 0; i < 2; i++) {
    await d.getByText("退回补充", { exact: true }).click();
    await d.getByLabel("退回原因").fill("请补充照片和说明");
    await d.getByText("确认退回").click();
    await s.getByLabel("补充说明").fill("已补充接头角度 " + i);
    if (i === 0) await s.locator("input[type=file]").setInputFiles(photo);
    await s.getByText("重新提交审核").click();
    await expect(d.locator(".status")).toHaveText("待派单");
  }
  expect(
    (await get(s, "notices")).filter(
      (n) => n.order_id === id && n.kind === "return",
    ),
  ).toHaveLength(2);
  expect((await get(a, path)).beforeCount).toBe(2);
  await d.locator("select").selectOption("4");
  await d.getByText("确认派单").click();
  await d.getByText("改派处理人").click();
  await d.locator("select").selectOption("3");
  await d.getByLabel("改派原因").fill("原处理人请假");
  await d.getByText("确认改派").click();
  await expect(d.getByText("确认接单")).toBeVisible();
  expect((await change(b, id, "accept", 6)).status()).toBe(403);
  await d.getByText("确认接单").click();
  const before = await get(a, "admin/stock");
  await d.locator("textarea").fill("接头和软管已更换");
  await d.locator("summary").filter({ hasText: "领用物资" }).click();
  for (const n of [1, 2]) {
    await d.getByText("添加物资", { exact: false }).click();
    await d.getByLabel("物资 " + n, { exact: true }).selectOption(String(n));
  }
  await d.getByLabel("数量 2").fill("99999");
  await d.getByText("确认完成维修").click();
  await expect(d.getByRole("alert")).toContainText("已回滚");
  expect(await get(a, "admin/stock")).toEqual(before);
  const same = await get(a, path);
  expect(same).toMatchObject({
    status: "IN_PROGRESS",
    version: 7,
    materials: [],
  });
  expect(same.logs.some((l) => l.action === "complete")).toBe(false);
  await d.getByLabel("数量 2").fill("2");
  await d.locator("input[type=file]").setInputFiles(photo);
  await d.getByText("确认完成维修").click();
  await expect(d).toContainText("¥41.00");
  await expect(s.getByText("申请返修")).toBeVisible();
  await s.getByText("申请返修").click();
  await s.getByLabel("返修原因").fill("修复后接口仍然漏水");
  await s.getByText("提交返修申请").click();
  await s.getByText("查看返修工单").click();
  await expect(s.getByText("查看原工单")).toBeVisible();
  const old = await get(a, path);
  expect(old.status).toBe("COMPLETED");
  expect(old.afterCount).toBe(1);
  expect(
    (
      await change(s, id, "rework", old.version, { content: "重复申请测试" })
    ).status(),
  ).toBe(409);
  const log = await get(a, "admin/audit?q=" + encodeURIComponent("#" + id));
  expect(
    log.items.filter((l) => l.action === "完工").map((l) => l.outcome),
  ).toEqual(["成功", "失败 409"]);
  await Promise.all([a.close(), b.close(), s.close()]);
});
test("字典停用保留历史选项，库存入库可查，系统页适配手机", async ({
  browser,
}) => {
  const p = await login(browser, "admin01"),
    name = "教学楼" + Date.now();
  await p.getByText("系统管理").click();
  await p.getByLabel("新增楼栋").fill(name);
  await p.getByRole("button", { name: "新增楼栋" }).click();
  const row = p.getByRole("row").filter({ hasText: name });
  const location = "闵行·" + name;
  await expect(row).toBeVisible();
  expect((await get(p, "options")).activeBuildings).toContain(location);
  await row.getByText("停用").click();
  await expect(row.getByText("启用", { exact: true })).toBeVisible();
  const options = await get(p, "options");
  expect(options.activeBuildings).not.toContain(location);
  expect(options.buildings).toContain(location);
  await p.getByText("维修时限").click();
  await expect(p.getByLabel("P2接单分钟")).toBeVisible();
  await p.getByText("操作审计").click();
  await expect(p.getByRole("table")).toContainText("新增字典项");
  await p.getByText("物资库存").click();
  const first = p.getByRole("row").filter({ hasText: "水龙头" }).first();
  await first.getByText("采购入库").click();
  await p.getByLabel("入库数量").fill("2");
  await p.getByText("确认入库").click();
  await expect(p.getByRole("table", { name: "出入库流水" })).toContainText(
    "+2 个",
  );
  await p.setViewportSize({ width: 375, height: 812 });
  expect(
    await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
  ).toBeTruthy();
  await p.close();
});

test("暂停人员后不可派单，时限和材料价格保留历史快照", async ({ browser }) => {
  const [s, a] = await Promise.all(
    ["student01", "admin01"].map((u) => login(browser, u)),
  );
  const put = async (path, options = {}) => {
    const { headerName, token } = await get(a, "auth/csrf");
    return a.request.put("/api/admin/" + path, {
      ...options,
      headers: { [headerName]: token },
    });
  };
  const rules = (await get(a, "admin/settings")).rules.find(
    (r) => r.priority === "P2",
  );
  const original = await create(s);
  try {
    expect((await put("rules/P2?response=17&completion=90")).ok()).toBeTruthy();
    const fresh = await create(s);
    expect(fresh.targetMinutes).toBe(17);
    expect((await get(a, "repair_orders/" + original.id)).targetMinutes).toBe(
      rules.response_minutes,
    );
    expect((await put("settings/staff/4?enabled=false")).ok()).toBeTruthy();
    expect((await get(a, "admins")).map((x) => x.id)).not.toContain(4);
    const workload = await (
      await send(a, "ai/admin/query", { data: { preset: "workload" } })
    ).json();
    expect(workload.workers.map((x) => x.id)).not.toContain(4);
    expect(
      (await change(a, fresh.id, "assign", 0, { assigneeId: 4 })).status(),
    ).toBe(400);
    expect((await put("settings/staff/3?enabled=false")).status()).toBe(409);
  } finally {
    await put("settings/staff/4?enabled=true");
    await put(
      "rules/P2?response=" +
        rules.response_minutes +
        "&completion=" +
        rules.completion_minutes,
    );
  }
  const id = await working(s, a, 3);
  const material = (await get(a, "admin/stock")).items.find(
    (m) => m.name === "合页",
  );
  const use = (quantity) =>
    change(a, id, "complete", 2, {
      resultDesc: "替换一副合页",
      materials: [{ materialId: material.id, quantity }],
    });
  expect((await use(1.5)).status()).toBe(400);
  expect((await use(1)).ok()).toBeTruthy();
  const price = (p) =>
    put("materials/" + material.id, {
      data: { price: p, threshold: material.threshold, enabled: true },
    });
  try {
    expect((await price(23)).ok()).toBeTruthy();
    expect((await get(a, "repair_orders/" + id)).materials[0].price).toBe(
      material.price,
    );
  } finally {
    await price(material.price);
  }
  await Promise.all([s.close(), a.close()]);
});

test("通知跨会话同步，标记已读后刷新保留，新工单仍未读", async ({
  browser,
}) => {
  const [student, first, second] = await Promise.all(
    ["student01", "admin01", "admin01"].map((u) => login(browser, u)),
  );
  const peer = process.env.CAMPUS_PEER_URL || "";
  const bell = (page) => page.getByRole("button", { name: "工单通知" });
  try {
    const order = await create(student, peer);
    await expect(first.locator(".queue")).toContainText(order.orderNo);
    await bell(first).click();
    await expect(first.locator(".events .unread").first()).toHaveAttribute(
      "href",
      "/admin/orders/" + order.id,
    );
    await expect(second.locator(".bell i")).toBeVisible();
    // In the two-instance run, write on the peer while both SSE connections stay on the first server.
    if (peer) {
      await first.route("**/api/notices/read?*", async (route) => {
        const url = new URL(route.request().url());
        const response = await route.fetch({
          url: peer + url.pathname + url.search,
        });
        await route.fulfill({ response });
      });
    }
    await first.getByText("全部标为已读", { exact: true }).click();
    await expect(first.locator(".bell i")).toHaveCount(0);
    await expect(second.locator(".bell i")).toHaveCount(0);
    const check = await second.request.get(peer + "/api/notices");
    const [last] = await check.json();
    expect(last.readThrough).toEqual(last.id);
    await second.reload();
    await expect(second.locator(".queue")).toBeVisible();
    await bell(second).click();
    await expect(second.locator(".events a").first()).toBeVisible();
    await expect(second.locator(".events .unread")).toHaveCount(0);
    await create(student, peer);
    await expect(second.locator(".bell i")).toHaveText("1");
    await expect(first.locator(".bell i")).toHaveText("1");
  } finally {
    await Promise.all([student.close(), first.close(), second.close()]);
  }
});
