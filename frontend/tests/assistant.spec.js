import { test, expect } from "@playwright/test";
import { readFileSync } from "node:fs";

async function login(page, user) {
  await page.goto("/login");
  await page.locator("#username").fill(user);
  await page.locator("#password").fill("CampusFix2026");
  await page.locator("form .primary").click();
  await page.getByLabel("助手", { exact: true }).click();
  const panel = page.locator("dialog.dispatcher");
  await expect(panel).toBeVisible();
  return panel;
}

async function ask(panel, question, typed = false) {
  const response = panel
    .page()
    .waitForResponse((r) => r.url().endsWith("/api/ai/chat"));
  if (typed) {
    await panel.locator("textarea").fill(question);
    await panel.locator("form button").click();
  } else
    await panel.getByRole("button", { name: question, exact: true }).click();
  const result = await response;
  expect(result.status()).toBe(200);
  return result.json();
}

test("手机助手跨页查看本人进度，拒绝跨账号、越权和失效上下文", async ({
  page,
}) => {
  await page.setViewportSize({ width: 375, height: 812 });
  const panel = await login(page, "student01");
  await expect
    .poll(async () => Math.round((await panel.boundingBox()).width))
    .toBe(375);
  const list = await ask(panel, "我的报修记录");
  const selected = list.personal[0];
  await panel.locator(".record").first().click();
  await expect(page).toHaveURL(new RegExp("/my/orders/" + selected.id + "$"));
  await page.getByLabel("助手", { exact: true }).click();
  const current = await ask(panel, "当前工单");
  expect(current.personal.map((o) => o.id)).toEqual([selected.id]);
  await expect(panel.locator(".previous")).toContainText("我的报修记录");
  const { headerName, token } = await (
    await page.request.get("/api/auth/csrf")
  ).json();
  const post = (data, path = "") =>
    page.request.post("/api/ai/chat" + path, {
      headers: { [headerName]: token },
      data,
    });
  expect((await post({ preset: "weekly" })).status()).toBe(403);
  expect((await post({ preset: "suggest" })).status()).toBe(403);
  expect(
    (await post({}, "/interpret?context=" + current.context)).status(),
  ).toBe(403);
  expect(
    (await post({ question: "这单进度", context: list.context })).status(),
  ).toBe(409);
  // 初始库第 2 单属于 teacher01
  const other = await post({ preset: "current", orderId: 2 });
  expect((await other.json()).personal).toEqual([]);
  await panel.getByText("新对话", { exact: true }).click();
  await expect(panel.locator(".previous")).toHaveCount(0);
});

test("助手周报和统计口径一致，导出 Markdown，跳转库存与设备", async ({
  page,
}) => {
  const panel = await login(page, "admin01");
  const { report } = await ask(panel, "维修周报");
  const stats = await page.request.get("/api/stats/repairs", {
    params: { from: report.start, to: report.end },
  });
  expect((await stats.json()).total).toBe(report.totals.total);
  const pending = page.waitForEvent("download");
  await panel.getByRole("button", { name: "下载报告" }).click();
  const file = await pending;
  expect(file.suggestedFilename()).toBe("维修周报-" + report.end + ".md");
  expect(readFileSync(await file.path(), "utf8")).toContain(
    "提交 " + report.totals.total + " 单",
  );
  await ask(panel, "低库存");
  await panel.locator("table button").first().click();
  await expect(page).toHaveURL(/admin\/stock\?q=/);
  await page.getByLabel("助手", { exact: true }).click();
  const { devices } = await ask(panel, "设备履历");
  await panel.locator(".record").first().click();
  await expect(page.locator(".assetLabel")).toContainText(devices[0].code);
  await page.getByLabel("助手", { exact: true }).click();
  const result = await ask(panel, "查询 " + devices[0].code);
  expect(result.history).toBeInstanceOf(Array);
  await expect(panel.getByText("AI 解读履历")).toBeVisible();
});

test("助手无模型时逐步补全报修，管理员追问保留周报条件", async ({ page }) => {
  const panel = await login(page, "student01");
  const status = await (await page.request.get("/api/ai/status")).json();
  test.skip(status.configured, "仅在关闭模型的环境里测试离线规则");
  await ask(panel, "洗手池接口漏水，放水时水滴到地面", true);
  const { draft } = await ask(panel, "闵行·第四教学楼 308", true);
  expect(draft).toMatchObject({
    building: "闵行·第四教学楼",
    room: "308",
    category: "水暖",
  });
  await panel.getByText("带入报修表单").click();
  await expect(page.getByLabel("房间号")).toHaveValue("308");
  await expect(page.getByLabel("楼栋")).toHaveValue("闵行·第四教学楼");
  const admin = await page.context().browser().newPage();
  try {
    const desk = await login(admin, "admin01");
    const { report } = await ask(desk, "维修周报");
    const narrowed = await ask(desk, "那水暖呢", true);
    expect(narrowed.report).toMatchObject({
      start: report.start,
      end: report.end,
      category: "水暖",
    });
    const campus = await ask(desk, "普陀校区的维修周报", true);
    expect(campus.report.building).toBe("普陀校区");
    expect(campus.report.buildings.length).toBeGreaterThan(0);
    expect(
      campus.report.buildings.every((row) => row.label.startsWith("普陀·")),
    ).toBe(true);
    await ask(desk, "查看 WT-005 的维修记录和备料", true);
    const parts = await ask(desk, "它的耗材充足吗", true);
    expect(parts.devices[0].code).toBe("WT-005");
    expect(parts.parts.rows).toBeInstanceOf(Array);
  } finally {
    await admin.close();
  }
});

test("校方模型按设备查备料、流式解读周报和履历、整理学生草稿", async ({
  browser,
}) => {
  test.skip(!process.env.CAMPUS_AI_TEST, "仅在隔离库以显式选项验证真实模型");
  test.setTimeout(260000);
  const admin = await browser.newPage(),
    student = await browser.newPage();
  try {
    const panel = await login(admin, "admin01");
    const interpret = async (label) => {
      await panel.getByText(label, { exact: true }).click();
      await expect(panel.getByText(label, { exact: true })).toBeVisible({
        timeout: 52000,
      });
      await expect(panel.locator(".brief")).toHaveText(/.{15}/);
      await expect(panel.locator(".brief")).not.toContainText(
        /无法生成|不可用|暂时|繁忙/,
      );
    };
    const device = await ask(panel, "查看 WT-005 的维修记录和备料", true);
    expect(device.source).toContain("ecnu-max");
    expect(device.devices[0].code).toBe("WT-005");
    await interpret("AI 解读履历");
    await ask(panel, "维修周报");
    await interpret("AI 解读报告");
    const downloading = admin.waitForEvent("download");
    await panel.getByText("下载报告").click();
    const reportFile = await downloading;
    expect(readFileSync(await reportFile.path(), "utf8")).toContain(
      await panel.locator(".brief").textContent(),
    );
    const filtered = await ask(panel, "那水暖呢", true);
    expect(filtered.report).toMatchObject({ category: "水暖" });
    expect(filtered.scope.period).toBe("week");
    const mobile = await login(student, "student01");
    const answer = await ask(mobile, "洗手池接口漏水，放水时水滴到地面", true);
    expect(answer.source).toContain("ecnu-plus");
    expect(answer.draft.category).toBe("水暖");
    const completed = await ask(mobile, "闵行·第四教学楼 308", true);
    expect(completed.draft).toMatchObject({
      building: "闵行·第四教学楼",
      room: "308",
      category: "水暖",
    });
  } finally {
    await admin.close();
    await student.close();
  }
});
