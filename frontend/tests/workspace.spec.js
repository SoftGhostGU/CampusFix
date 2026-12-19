import { test, expect } from "@playwright/test";
async function login(page, account) {
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto("/login");
  await page.locator("#username").fill(account);
  await page.locator("#password").fill("CampusFix2026");
  await page.locator("form .primary").click();
  await expect(page.locator(".ticket").first()).toBeVisible();
}

test("工单工作区按斜杠搜索，切单保留队列，详情与助手不重叠", async ({
  page,
}) => {
  await login(page, "admin01");
  await page.keyboard.press("/");
  await expect(page.locator(".keyword input")).toBeFocused();
  await page.locator(".ticket").first().click();
  const first = page.locator(".ticket").first(),
    second = page.locator(".ticket").nth(1);
  await expect(first).toHaveAttribute("aria-current", "true");
  await page.getByLabel("下一张工单").click();
  await expect(second).toHaveAttribute("aria-current", "true");
  await page.getByLabel("上一张工单").click();
  await expect(first).toHaveAttribute("aria-current", "true");
  await page.getByLabel("助手", { exact: true }).click();
  const panel = page.locator("dialog.dispatcher.pinned");
  await expect(panel).toBeVisible();
  const drawer = await page.locator(".drawer").boundingBox(),
    side = await panel.boundingBox();
  expect(drawer.x + drawer.width).toBeLessThanOrEqual(side.x + 1);
  await page.keyboard.press("Escape");
  await expect(panel).toHaveCount(0);
  await expect(first).toHaveAttribute("aria-current", "true");
});

test("待评价只返回本人未评分完工单，设备编号可以直接带入手机表单", async ({
  page,
}) => {
  await login(page, "student01");
  const data = await (
    await page.request.get("/api/repair_orders?size=50")
  ).json();
  await expect(page.locator(".featured")).toBeVisible();
  await page
    .locator(".tabs")
    .getByText(/待评价/)
    .click();
  await expect(page).toHaveURL(/status=REVIEW/);
  await expect(page.locator(".ticket").first()).toContainText("去评价");
  const pending = await (
    await page.request.get("/api/repair_orders?status=REVIEW&size=50")
  ).json();
  expect(pending.total).toBe(data.reviewCount);
  expect(
    pending.items.every(
      (o) => o.reporter_id === 1 && o.status === "COMPLETED" && !o.rating,
    ),
  ).toBe(true);
  await page.getByText("输入设备编号").click();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByLabel("设备编号", { exact: true }).fill("WT-005");
  await page.getByText("查询设备").click();
  await expect(page.locator(".assetType")).toContainText("水暖");
  await expect(page.locator(".assetLookup")).toContainText("闵行·化学楼 / 103");
  await expect(page.locator(".projectChoices")).toContainText("水槽排水缓慢");
  await expect(page.locator(".projectChoices")).not.toContainText("花洒");
  await page.locator(".priorityChoices .P0").click();
  await expect(page.getByLabel("紧急程度", { exact: true })).toHaveValue("P0");
  await expect(page.getByText("提交工单", { exact: true })).toBeInViewport();
});

test("上期日数据按相同楼栋对齐，周报在并排和手机全屏间保留", async ({
  page,
}) => {
  await login(page, "admin01");
  await page.getByText("维修统计").click();
  await expect(page.locator(".metrics")).toBeVisible();
  const from = await page.getByLabel("开始日期").inputValue(),
    to = await page.getByLabel("结束日期").inputValue();
  const previous = (d) =>
    new Date(Date.parse(d) - 7 * 86400000).toISOString().slice(0, 10);
  const stats = async (a, b) =>
    (
      await page.request.get("/api/stats/repairs", {
        params: { from: a, to: b, building: "闵行·第四教学楼" },
      })
    ).json();
  const current = await stats(from, to),
    prior = await stats(previous(from), previous(to));
  expect(current.previousDaily).toEqual(prior.daily);
  expect(Number(current.materialCost)).toBeGreaterThanOrEqual(0);
  await page.getByText("查看周报").click();
  const report = page.getByText("下载报告");
  await expect(report).toBeVisible();
  await expect(page.locator("dialog.pinned")).toBeVisible();
  await page.setViewportSize({ width: 375, height: 812 });
  await expect(page.locator("dialog:modal")).toBeVisible();
  await expect(report).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 900 });
  await expect(page.locator("dialog.pinned")).toBeVisible();
  await expect(report).toBeVisible();
  await page.getByLabel("关闭调度助手").click();
  await page.locator(".plot").press("ArrowRight");
  await expect(page.locator(".readout")).toContainText(from);
});

test("华师大校区约束楼栋、切换清空位置，公共区域支持常见项目", async ({
  page,
}) => {
  await login(page, "student01");
  await page.getByText("我要报修", { exact: true }).click();
  const zone = page.getByLabel("校区", { exact: true }),
    building = page.getByLabel("楼栋", { exact: true });
  await zone.selectOption("普陀校区");
  await building.selectOption("普陀·同普路12号楼");
  await building.selectOption("普陀·思群堂");
  await expect(building.locator("option[value='普陀·物理楼']")).toContainText(
    "格致楼",
  );
  await expect(building.locator("option[value='普陀·中北6舍']")).toHaveCount(0);
  await building.selectOption("普陀·中北18舍");
  await page.getByLabel("房间号").fill("305");
  await zone.selectOption("闵行校区");
  await expect(building).toHaveValue("");
  await expect(page.getByLabel("房间号")).toHaveValue("");
  await expect(building.locator("option[value='普陀·中北18舍']")).toHaveCount(
    0,
  );
  const dorms = building.locator(
    "optgroup[label='闵行校区 · 虹梅南路学生公寓'] option",
  );
  await expect(dorms).toHaveCount(16);
  await expect(dorms.nth(1)).toHaveText("闵行·虹梅南路2号楼");
  await building.selectOption("闵行·虹梅南路6号楼");
  await building.selectOption("闵行·夏雨厅");
  await building.selectOption("闵行·剑川路6号楼");
  await page.getByLabel("房间号").fill("3层东盥洗室");
  await page.locator(".types").getByText("水暖").click();
  await page.getByText("盥洗室水龙头漏水", { exact: true }).click();
  await expect(page.getByPlaceholder(/请描述/)).toHaveValue("盥洗室水龙头漏水");
});

test("按校区过滤统计、热力图、工单与设备", async ({ page }) => {
  await login(page, "admin01");
  await page.getByText("维修统计").click();
  await page.locator("main.stats select").selectOption("普陀校区");
  const buildings = page.getByRole("table", { name: "楼栋报修明细" });
  await expect(buildings).toContainText("普陀·中北18舍");
  await expect(buildings).not.toContainText("闵行·");
  const grid = page.getByRole("table", { name: "楼栋故障热力图" });
  await expect(grid).toContainText("普陀·中北18舍");
  await expect(grid).not.toContainText("闵行·");
  await page.locator(".charts a").first().click();
  await expect(page.locator(".queue .locationPick select")).toHaveValue(
    "普陀校区",
  );
  await expect(page.locator(".ticket").first()).toContainText("普陀·");
  await page.getByText("设备档案", { exact: true }).click();
  await page.getByLabel("楼栋筛选").selectOption("闵行校区");
  const table = page.getByRole("table", { name: "设备台账" });
  await expect(table).toContainText("闵行·化学楼");
  await expect(table).not.toContainText("普陀·");
});

test("手机报修的错误定位、更多类型、替换和断网后仅重传失败照片", async ({
  page,
}) => {
  await login(page, "student01");
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/my/orders/new");
  await page.getByText("提交工单", { exact: true }).click();
  const summary = page.locator(".errorSummary");
  await expect(summary).toBeFocused();
  await summary.getByText("请选择校区").click();
  await expect(page.locator("#report-campus")).toBeFocused();
  await page.getByLabel("校区", { exact: true }).selectOption("普陀校区");
  await page.getByLabel("楼栋", { exact: true }).selectOption("普陀·文史楼");
  await page.getByLabel("房间号").fill("204");
  await expect(page.locator(".types button")).toHaveCount(3);
  await page.locator(".moreTypes").click();
  await page.locator(".types").getByText("多媒体").click();
  await page.locator(".moreTypes").click();
  await expect(page.locator(".types [data-state=on]")).toHaveText("多媒体");
  await page.getByPlaceholder(/请描述/).fill("讲台话筒声音断断续续");
  const photo = "../database/fixtures/sink.jpg";
  const png = {
    name: "screen.png",
    mimeType: "image/png",
    buffer: await page.locator(".types").screenshot(),
  };
  await page.locator("input[type=file]").setInputFiles([photo, photo]);
  const chooser = page.waitForEvent("filechooser");
  await page.getByLabel("替换照片 2").click();
  await (await chooser).setFiles(png);
  await expect(page.locator(".thumbs img")).toHaveCount(2);
  const uploads = [];
  await page.route("**/api/repair_orders/photos", async (route) => {
    uploads.push(
      route.request().postDataBuffer().includes(Buffer.from("screen.png")),
    );
    if (uploads.length === 2) await route.abort();
    else await route.continue();
  });
  await page.getByText("提交工单", { exact: true }).click();
  await expect(page.locator("#report-photos")).toContainText("第 2 张上传失败");
  await expect(page.getByLabel("房间号")).toHaveValue("204");
  await page.getByText("重试上传").click();
  await expect(page.locator(".detailTitle")).toContainText("讲台话筒");
  expect(uploads).toEqual([false, true, true]);
});

test("管理端排序和单独移除条件，完工后保留详情直到主动切换", async ({
  page,
}) => {
  await login(page, "admin01");
  await page.setViewportSize({ width: 1366, height: 768 });
  await page.goto(
    "/admin/orders?building=" +
      encodeURIComponent("闵行校区") +
      "&status=IN_PROGRESS",
  );
  await page.getByLabel("排序，当前最新提交").click();
  await page.getByText("最早提交", { exact: true }).click();
  await expect(page).toHaveURL(/sort=asc/);
  await page.getByLabel("移除筛选 闵行校区").click();
  await expect(page).not.toHaveURL(/building/);
  await expect(page).toHaveURL(/IN_PROGRESS/);
  const row = page.locator(".ticket").filter({ hasText: "填写结果" }).first();
  await row.click();
  const url = page.url();
  const panel = page.locator(".drawer");
  await panel.getByPlaceholder(/填写处理方式/).fill("已更换配件并完成现场测试");
  await panel.getByText("确认完成维修").click();
  await expect(panel).toContainText("已完成，已移出维修中");
  await expect(page).toHaveURL(url);
  await panel.getByText("查看下一单").click();
  await expect(page).not.toHaveURL(url);
  await expect(page.locator(".drawer .status")).toHaveText("维修中");
  await expect(page.locator(".drawer")).toHaveCSS("animation-name", "none");
});
test("小屏键盘可用空间和个人资料失败保留", async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 640 });
  await page.goto("/login");
  await expect(page.locator(".login figure")).toHaveCSS("height", "120px");
  await page.locator("#password").focus();
  await page.setViewportSize({ width: 360, height: 320 });
  await expect(page.locator(".login .primary")).toBeInViewport({ ratio: 1 });
  await login(page, "student01");
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/profile");
  const save = page.getByText("保存修改"),
    name = page.getByLabel("姓名");
  await expect(save).toBeDisabled();
  const original = await name.inputValue();
  await name.fill("校内测试");
  await page.route("**/api/me", (route) =>
    route.request().method() === "PATCH" ? route.abort() : route.continue(),
  );
  await save.click();
  await expect(page.locator(".profilePage .error")).toBeVisible();
  await expect(name).toHaveValue("校内测试");
  await name.fill(original);
  await expect(save).toBeDisabled();
});
