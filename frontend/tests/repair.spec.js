import { test, expect } from "@playwright/test";
import { resolve } from "node:path";
import { readFileSync } from "node:fs";

const shot = async (p, name) => {
  await expect(p.locator(".toast")).toHaveCount(0);
  await p.mouse.move(1, 1);
  await p.evaluate(async () => {
    await document.fonts.ready;
    await Promise.all([...document.images].map((img) => img.decode()));
  });
  expect(
    await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
  ).toBeTruthy();
  if (process.env.CAPTURE)
    await p.screenshot({
      path: resolve(process.env.CAPTURE, name + ".png"),
      animations: "disabled",
    });
};
const fillLogin = async (p, id) => {
  await p.locator("#username").fill(id);
  await p.locator("#password").fill("CampusFix2026");
  await p.getByRole("button", { name: "登录", exact: true }).click();
  await expect(p.locator(".queue")).toBeVisible();
};
test("双会话报修、派单、接单、完工和评价", async ({ browser }) => {
  const phone = await browser.newPage({
    viewport: { width: 390, height: 844 },
  });
  const desk = await browser.newPage({
    viewport: { width: 1440, height: 900 },
  });
  for (const p of [desk, phone]) {
    p.on("pageerror", (e) => console.log(e.message));
    p.on("response", (r) => {
      if (r.status() >= 400 && !r.url().endsWith("/api/me"))
        console.log(r.status(), r.url());
    });
  }
  await Promise.all([desk.goto("/login"), phone.goto("/login")]);
  await expect(phone.locator("form .primary")).toBeInViewport({ ratio: 1 });
  await expect(desk.locator("form .primary")).toBeVisible();
  await shot(desk, "login");
  await shot(phone, "login-small");
  await Promise.all([
    fillLogin(phone, "student01"),
    fillLogin(desk, "admin01"),
  ]);
  const title = "洗手池下方漏水";
  await phone.getByText("我要报修").click();
  await phone.locator(".types").getByText("水暖").click();
  await expect(phone.locator(".types [data-state=on]")).toHaveText("水暖");
  await phone.getByLabel("楼栋").selectOption({ label: "闵行·剑川路6号楼" });
  await phone.getByLabel("房间号").fill("402");
  await phone
    .getByPlaceholder(/请描述/)
    .fill(title + "，排水时接口处有水滴落。");
  await shot(phone, "new");
  await phone
    .locator("input[type=file]")
    .setInputFiles("../database/fixtures/sink.jpg");
  await phone.route("**/api/repair_orders/*/image", (route) => route.abort(), {
    times: 1,
  });
  await phone.getByText("提交工单").click();
  await expect(phone.locator("article h1")).toHaveText(title);
  const id = phone.url().split("/").pop();
  console.log("工单", id);
  await phone.getByRole("button", { name: "重新加载" }).click();
  await expect(phone.locator(".photo img")).toBeVisible();
  const no = await phone.locator(".detailsHead small").innerText();
  const row = desk.locator(".ticket").filter({ hasText: no });
  await expect(row).toContainText(no);
  await row.click();
  const panel = desk.locator(".drawer");
  await expect(panel.locator("h1")).toHaveText(title);
  await expect(panel.locator(".detailsHead")).toContainText(no);
  await expect(panel).toHaveCSS("width", "420px");
  await desk.locator(".ticket").nth(1).click();
  await expect(panel.locator(".detailsHead")).not.toContainText(no);
  await row.click();
  await expect(panel.locator(".detailsHead")).toContainText(no);
  await expect(panel.locator(".status")).toHaveText("待派单");
  await panel.locator("select").selectOption({ label: "陈师傅（我）" });
  await panel.getByText("确认派单").click();
  await expect(panel.getByText("确认接单")).toBeVisible();

  await panel.getByText("确认接单").click();
  await expect(panel.locator(".status")).toHaveText("维修中");
  await expect(panel.locator(".photo img")).toBeVisible();
  await expect(panel.locator(".operations .primary")).toBeInViewport({
    ratio: 1,
  });
  await expect(row).toHaveAttribute("aria-current", "true");
  await panel
    .locator("textarea")
    .fill("已更换排水管密封圈，放水测试后接口不再漏水。");
  desk.once("dialog", (dialog) => dialog.dismiss());
  await desk.getByLabel("退出登录").click();
  await expect(panel.locator("textarea")).toHaveValue(/已更换排水管/);
  await panel.locator("h1").click();
  expect(
    await panel.evaluate(
      (el) =>
        el.clientWidth === el.scrollWidth && el.scrollHeight <= el.clientHeight,
    ),
  ).toBeTruthy();
  await expect(desk.getByLabel("下一页")).toBeInViewport({ ratio: 1 });
  await shot(desk, "detail");
  await panel.locator("textarea").clear();
  await expect(phone.locator(".status")).toHaveText("维修中");
  await shot(phone, "mobile");
  await desk.getByRole("button", { name: "关闭详情" }).click();
  await shot(desk, "queue");
  await row.click();
  await desk
    .locator(".tabs")
    .getByRole("button", { name: /待派单/ })
    .click();
  await expect(panel).toHaveCount(0);
  await expect(desk.locator(".ticket .status").first()).toHaveText("待派单");
  await desk.getByLabel("重置筛选").click();
  await expect(row).toBeVisible();
  await desk.getByLabel("下一页").click();
  await expect(row).toHaveCount(0);
  await desk.getByLabel("上一页").click();
  await expect(row).toBeVisible();
  await desk.getByLabel("搜索工单号或故障描述").fill(no);
  await expect(desk.locator(".ticket")).toHaveCount(1);
  await desk.getByLabel("重置筛选").click();
  await expect(desk.locator(".ticket")).toHaveCount(10);
  await desk.getByText("提交日期", { exact: true }).click();
  await desk.getByText("近 7 天", { exact: true }).click();
  await expect(desk).toHaveURL(/from=/);
  await desk.getByLabel("重置筛选").click();
  await row.click();
  await panel
    .locator("textarea")
    .fill("已更换排水管密封圈，放水测试后接口不再漏水。");
  await panel.getByText("确认完成维修").click();
  await expect(panel.locator(".status")).toHaveText("已完成");
  await expect(phone.locator(".outcome")).toContainText("密封圈");
  await phone.getByLabel("5 星").click();
  await phone.getByLabel("评价内容").fill("上门很及时，已经不漏水了。");
  await phone.getByText("提交评价").scrollIntoViewIfNeeded();
  await shot(phone, "review");
  await phone.getByText("提交评价").click();
  await expect(phone.getByText("5 分")).toBeVisible();
  await expect(panel.getByText("5 分")).toBeVisible();
  await expect(panel.locator("li")).toHaveCount(4);
  await desk.getByText("维修统计").click();
  await expect(desk.locator(".metrics")).toContainText(/\d+ 条评价/);
  await expect(desk.getByRole("table")).toHaveCount(4);
  const buildings = desk.getByRole("table", { name: "楼栋报修明细" });
  const total = await desk.locator(".metrics strong").first().innerText();
  const rows = await buildings
    .locator("tbody tr")
    .evaluateAll((rows) =>
      rows.map((row) =>
        [...row.querySelectorAll("td")].map((cell) => Number(cell.innerText)),
      ),
    );
  expect(rows.reduce((sum, row) => sum + row[0], 0)).toBe(Number(total));
  for (const [count, active, completed, canceled] of rows)
    expect(count).toBe(active + completed + canceled);
  await expect(
    desk.getByRole("table", { name: "维修人员工作量" }),
  ).toContainText("陈师傅");
  await expect(desk.locator(".waiting")).not.toContainText("NaN");
  await shot(desk, "stats");
  const buildingSelect = desk.getByRole("combobox", {
    name: "楼栋",
    exact: true,
  });
  await buildingSelect.selectOption({ label: "闵行·剑川路6号楼" });
  await desk.locator(".charts a").filter({ hasText: "水暖" }).click();
  await expect(row).toBeVisible();
  await desk.goBack();
  await expect(buildingSelect).toHaveValue("闵行·剑川路6号楼");
  await expect(desk.locator(".metrics")).toBeVisible();
  await expect(buildings.locator("tbody tr")).toHaveCount(1);
  await buildings.getByRole("link", { name: "闵行·剑川路6号楼" }).click();
  await expect(buildingSelect).toHaveValue("闵行·剑川路6号楼");
  await expect(row).toBeVisible();
  await phone.getByText("个人中心").click();
  await expect(phone.getByLabel("姓名")).toHaveValue("周同学");
  await expect(phone.getByRole("table", { name: "最近报修" })).toContainText(
    title,
  );
  await shot(phone, "profile");
  console.log("评价已持久化", no);
});
test("减少动效、学生撤回确认与返回列表", async ({ browser }) => {
  const p = await browser.newPage({
    viewport: { width: 390, height: 844 },
    reducedMotion: "reduce",
  });
  await p.goto("/login");
  await expect(p.locator(".login img")).toHaveCSS("transform", "none");
  await fillLogin(p, "student01");
  await p.locator(".ticket").filter({ hasText: "待派单" }).first().click();
  await p.getByText("撤回报修", { exact: true }).click();
  await expect(p.getByRole("alertdialog")).toBeVisible();
  await p.getByText("保留工单").click();
  await expect(p.getByRole("alertdialog")).toHaveCount(0);
  await expect(p.locator(".status")).toHaveText("待派单");
  await p.locator(".detailsHead button").click();
  await expect(p.locator(".queue")).toBeVisible();
});

test("统计加载失败可以原地重试", async ({ page }) => {
  await page.goto("/login");
  await fillLogin(page, "admin01");
  await page.route("**/api/stats/repairs?*", (route) => route.abort(), {
    times: 1,
  });
  await page.getByText("维修统计").click();
  await page.getByRole("button", { name: "重试" }).click();
  await expect(page.locator(".metrics")).toBeVisible();
});

test("资料未保存时可取消离开，保存后退出无需二次确认", async ({ page }) => {
  await page.goto("/login");
  await fillLogin(page, "teacher01");
  await page.getByText("个人中心").click();
  const input = page.getByLabel("姓名");
  const initial = await input.inputValue();
  await input.fill(initial + " ");
  page.once("dialog", (dialog) => dialog.dismiss());
  await page.getByText("返回工单").click();
  await expect(input).toHaveValue(initial + " ");
  await page.getByText("保存修改").click();
  await expect(page.locator(".toast")).toHaveText("个人资料已保存");
  await expect(input).toHaveValue(initial);
  await page.getByText("退出登录").click();
  await expect(page.locator("#username")).toBeVisible();
});
test("多图排序、本人重复提醒、跨会话通知与完工对照", async ({ browser }) => {
  const student = await browser.newContext({
    viewport: { width: 375, height: 812 },
  });
  const phone = await student.newPage();
  const desk = await browser.newPage({
    viewport: { width: 1366, height: 768 },
  });
  const other = await browser.newPage();
  await Promise.all([phone, desk, other].map((p) => p.goto("/login")));
  await Promise.all([
    fillLogin(phone, "student01"),
    fillLogin(desk, "admin01"),
    fillLogin(other, "teacher01"),
  ]);
  const room = "A" + Date.now(),
    description = "雨后窗框右侧渗水" + room;
  async function start(p) {
    await p.getByText("我要报修").click();
    await p.locator(".types").getByText("门窗").click();
    await p.getByLabel("楼栋").selectOption({ label: "闵行·剑川路15号楼" });
    await p.getByLabel("房间号").fill(room);
  }
  await start(phone);
  await phone.getByLabel("紧急程度").selectOption("P0");
  await phone.getByPlaceholder(/请描述/).fill(description);
  const input = phone.locator("input[type=file]");
  const png = {
    name: "test.png",
    mimeType: "image/png",
    buffer: await phone.locator(".types").screenshot(),
  };
  const jpg = "../database/fixtures/sink.jpg";
  await input.setInputFiles(Array(6).fill(png));
  await expect(phone.getByRole("alert")).toContainText("最多上传");
  await input.setInputFiles(jpg);
  await input.setInputFiles([png, png]);
  await phone.getByLabel("删除照片 3").click();
  await phone.getByLabel("前移照片 2").click();
  await phone.getByText("提交工单").click();
  await expect(phone.locator(".target")).toContainText("P0");
  const id = phone.url().split("/").pop(),
    path = "/api/repair_orders/" + id;
  expect(
    (await phone.request.get(path + "/image")).headers()["content-type"],
  ).toBe("image/png");
  expect(
    (await phone.request.get(path + "/image?index=1")).headers()[
      "content-type"
    ],
  ).toBe("image/jpeg");
  expect((await other.request.get(path + "/image?index=1")).status()).toBe(404);
  const duplicate =
    "/api/repair_orders/duplicates?" +
    new URLSearchParams({
      category: "门窗",
      building: "闵行·剑川路15号楼",
      room,
    });
  expect((await (await other.request.get(duplicate)).json()).found).toBe(false);
  const page = await phone.context().newPage();
  await page.goto("/my/orders");
  await start(page);
  await expect(page.getByText("查看已有工单")).toHaveAttribute(
    "href",
    "/my/orders/" + id,
  );
  await page.close();
  await desk.getByLabel("工单通知").click();
  await desk.locator(".events a").filter({ hasText: description }).click();
  const panel = desk.locator(".drawer");
  await panel.locator("select").selectOption({ label: "陈师傅（我）" });
  await panel.getByText("确认派单").click();
  await panel.getByText("确认接单").click();
  await panel.locator("textarea").fill("更换窗框密封条并检查渗水情况");
  await panel.locator("input[type=file]").setInputFiles([png, png]);
  await panel.getByText("确认完成维修").click();
  await expect(phone.getByText("维修前后对照")).toBeVisible();
  await expect(phone.locator(".strip button")).toHaveCount(4);
  await phone.getByText("维修完成 1", { exact: true }).click();
  await phone.getByLabel("查看原图").click();
  await phone.keyboard.press("ArrowRight");
  await expect(phone.locator("dialog")).toContainText("4 / 4");
  await phone.keyboard.press("Escape");
  await expect(phone.locator("dialog")).not.toBeVisible();
  expect(
    (await other.request.get(path + "/image?stage=after&index=1")).status(),
  ).toBe(404);
  expect(
    (await (await other.request.get("/api/notices")).json()).some(
      (e) => String(e.order_id) === id,
    ),
  ).toBe(false);
  expect((await (await phone.request.get(duplicate)).json()).found).toBe(false);
  await shot(phone, "compare");
  await Promise.all([student.close(), desk.close(), other.close()]);
});

test("统计热力图、按筛选导出、预警队列和主题偏好", async ({ page }) => {
  await page.goto("/login");
  await fillLogin(page, "admin01");
  await page.getByText("维修统计").click();
  // Both routes have a building filter. Wait for the statistics view before changing it.
  await page
    .locator("main.stats")
    .getByLabel("楼栋")
    .selectOption({ label: "闵行·剑川路6号楼" });
  const grid = page.getByRole("table", { name: "楼栋故障热力图" });
  await expect(grid.locator("tbody tr")).toHaveCount(1);
  const [download] = await Promise.all([
    page.waitForEvent("download", { timeout: 10000 }),
    page.getByText("导出 Excel").click(),
  ]);
  expect(download.suggestedFilename()).toMatch(/维修统计_.*\.xlsx$/);
  expect(await download.failure()).toBeNull();
  if (process.env.CAPTURE)
    await download.saveAs(resolve(process.env.CAPTURE, "stats.xlsx"));
  await grid.getByRole("link").first().click();
  await expect(page).toHaveURL(/category=/);
  await expect(page.locator(".ticket").first()).toBeVisible();
  await page.getByLabel("重置筛选").click();
  await page.getByText("时限预警").click();
  await expect(page).toHaveURL(/attention=risk/);
  await page.getByLabel("工单通知").click();
  await page.getByText("深色模式").click();
  await page.reload();
  await expect(page.locator("html")).toHaveAttribute("data-theme", "dark");
  await expect(page.locator(".queue")).toBeVisible();
  await shot(page, "dark");
  await page.setViewportSize({ width: 375, height: 812 });
  await page.getByText("维修统计").click();
  await expect(grid).toBeVisible();
  await shot(page, "stats-small");
});

test("调度方案仅允许本人确认，冲突回滚，勾选生效且不可重放", async ({
  browser,
}) => {
  const [desk, other, phone] = await Promise.all([
    browser.newPage(),
    browser.newPage(),
    browser.newPage(),
  ]);
  await Promise.all([desk, other, phone].map((p) => p.goto("/login")));
  await Promise.all([
    fillLogin(desk, "admin01"),
    fillLogin(other, "admin02"),
    fillLogin(phone, "student01"),
  ]);
  async function post(page, path, options, status = 200) {
    const { headerName, token } = await (
      await page.request.get("/api/auth/csrf")
    ).json();
    const res = await page.request.post("/api/" + path, {
      ...options,
      headers: { [headerName]: token },
    });
    expect(res.status()).toBe(status);
    return res.json();
  }
  const create = async () =>
    post(
      phone,
      "repair_orders",
      {
        multipart: {
          requestId: crypto.randomUUID(),
          category: "水暖",
          priority: "P0",
          building: "闵行·第四教学楼",
          room: "204",
          description: "演示排水管接口漏水",
          image: {
            name: "sink.jpg",
            mimeType: "image/jpeg",
            buffer: readFileSync("../database/fixtures/sink.jpg"),
          },
        },
      },
      201,
    );
  const x = await create(),
    y = await create();
  const query = "ai/admin/query",
    confirm = "ai/admin/confirm",
    body = { data: { preset: "suggest" } };
  await post(phone, query, body, 403);
  const { plan } = await post(desk, query, body);
  const approval = { data: { token: plan.token, ids: [x.id, y.id] } };
  await post(other, confirm, approval, 409);
  await post(
    desk,
    confirm,
    { data: { token: plan.token, ids: [x.id, x.id] } },
    400,
  );
  await post(other, "repair_orders/" + y.id + "/assign", {
    data: { version: 0, assigneeId: plan.items[0].worker.id },
  });
  await post(desk, confirm, approval, 409);
  const detail = async (id) =>
    (await desk.request.get("/api/repair_orders/" + id)).json();
  expect((await detail(x.id)).status).toBe("PENDING");
  await desk.getByLabel("智能调度", { exact: true }).click();
  const panel = desk.locator("dialog.dispatcher");
  await panel.getByText("推荐派单方案").click();
  await expect(panel.locator("label.job").first()).toBeVisible();
  await shot(desk, "dispatch");
  for (const row of await panel.locator("label.job").all()) {
    if (!(await row.innerText()).includes(x.orderNo))
      await row.getByRole("checkbox").uncheck();
  }
  const pending = desk.waitForRequest((r) =>
    r.url().endsWith("/ai/admin/confirm"),
  );
  await panel.getByText("确认派单（1）").click();
  await expect(panel.getByText("已派发 1 张工单")).toBeVisible();
  const request = await pending;
  await post(desk, confirm, { data: request.postDataJSON() }, 409);
  expect((await detail(x.id)).status).toBe("ASSIGNED");
  await panel.getByRole("button", { name: "人员负载", exact: true }).click();
  await expect(panel.getByRole("table")).toContainText("陈师傅");
  await desk.setViewportSize({ width: 375, height: 812 });
  await shot(desk, "dispatch-small");
  await Promise.all([phone.close(), desk.close(), other.close()]);
});

test("校方模型识图、工具调用、向量案例和统计流式解读", async ({ browser }) => {
  test.skip(!process.env.CAMPUS_AI_TEST, "仅在隔离库以显式选项验证真实模型");
  test.setTimeout(210000);
  const phone = await browser.newPage({
      viewport: { width: 390, height: 850 },
    }),
    desk = await browser.newPage();
  await Promise.all([phone.goto("/login"), desk.goto("/login")]);
  await Promise.all([
    fillLogin(phone, "student01"),
    fillLogin(desk, "admin01"),
  ]);
  await phone.getByText("我要报修").click();
  await phone.getByLabel("楼栋").selectOption({ label: "闵行·剑川路6号楼" });
  await phone.getByLabel("房间号").fill("AI402");
  await phone.getByPlaceholder(/请描述/).fill("接口漏水");
  await phone
    .locator("input[type=file]")
    .setInputFiles("../database/fixtures/sink.jpg");
  await phone.getByText("AI 识别并拟写报修单").click();
  await expect(phone.locator(".draftAid .suggestion")).toContainText("水暖", {
    timeout: 51000,
  });
  await shot(phone, "draft");
  await phone.getByText("替换描述、类型和紧急程度").click();
  await phone.getByLabel("紧急程度").selectOption("P0");
  await phone.getByText("提交工单").click();
  await expect(phone.locator("article h1")).toBeVisible();
  const number = await phone.locator(".detailsHead small").innerText();
  await desk.getByLabel("智能调度", { exact: true }).click();
  const panel = desk.locator("dialog.dispatcher");
  await panel
    .getByLabel("调度问题", { exact: true })
    .fill("把今天所有紧急的水暖工单分给工作量最少的师傅");
  await panel.getByLabel("发送调度问题").click();
  await expect(
    panel.locator("label.job").filter({ hasText: number }),
  ).toBeVisible({ timeout: 52000 });
  await panel.getByRole("button", { name: "近 7 天统计" }).click();
  await panel.getByText("AI 解读统计").click();
  await expect(panel.locator(".response p")).toHaveText(/.{15}/, {
    timeout: 50000,
  });
  await expect(panel.getByText("AI 解读统计")).toBeVisible({ timeout: 50000 });
  await expect(panel.locator(".response p")).not.toContainText("不可用");
  await expect(panel.locator(".response p")).not.toContainText("无法生成");
  await panel.getByLabel("关闭调度助手").click();
  const activeRow = desk.locator(".ticket").filter({ hasText: number });
  await expect(activeRow).toBeVisible({ timeout: 6000 });
  await activeRow.click();
  const d = desk.locator(".drawer");
  await d.locator("select").selectOption({ label: "陈师傅（我）" });
  await d.getByText("确认派单").click();
  await d.getByText("确认接单").click();
  await d.getByText("AI 维修建议").click();
  await d.locator(".matchPhoto input").check();
  await d.getByText("查找案例并分析").click();
  await expect(d.locator(".repairAid")).toContainText("图文向量", {
    timeout: 108000,
  });
  await expect(d.locator(".repairAid")).not.toContainText("暂未给出");
  console.log(
    await d.locator(".repairAid .suggestion>small").last().innerText(),
  );
  await d.locator("textarea").fill("更换了密封圈，试水正常");
  await d.getByText("AI 整理维修记录").click();
  await expect(d.locator(".reportAid p")).toContainText("密封圈", {
    timeout: 50000,
  });
  await d.getByText("采用这份记录").click();
  await expect(d.locator("textarea")).toHaveValue(/密封圈/);
  await Promise.all([phone.close(), desk.close()]);
});
