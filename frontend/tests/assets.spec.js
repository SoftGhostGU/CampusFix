import { test, expect } from "@playwright/test";
import jsQR from "jsqr";
import { readFileSync } from "node:fs";

async function login(page, user) {
  await page.locator("#username").fill(user);
  await page.locator("#password").fill("CampusFix2026");
  await page.locator("form .primary").click();
}
async function post(page, path, data, expected = 200) {
  const { headerName, token } = await (
    await page.request.get("/api/auth/csrf")
  ).json();
  const response = await page.request.post("/api/" + path, {
    headers: { [headerName]: token },
    ...data,
  });
  expect(response.status()).toBe(expected);
  return response.json();
}
test("设备二维码登录回跳、资产权限、位置校验、成本与返修履历", async ({
  browser,
}) => {
  const admin = await browser.newPage(),
    user = await browser.newPage({ viewport: { width: 375, height: 812 } });
  await admin.goto("/login");
  await login(admin, "admin01");
  await expect(admin.locator(".queue")).toBeVisible();
  await admin.goto("/admin/assets");
  const code = "QR-" + Date.now();
  await admin.getByText("登记设备", { exact: true }).click();
  const dialog = admin.locator("dialog");
  await dialog.getByLabel("设备编号").fill(code);
  await dialog.getByLabel("设备名称").fill("实验楼水槽");
  await dialog.getByLabel("楼栋").selectOption("闵行·第四教学楼");
  await dialog.getByLabel("房间号").fill("206");
  await dialog.getByLabel("故障类型").selectOption("水暖");
  await dialog.getByText("保存档案").click();
  await expect(admin.locator(".assetLabel")).toContainText(code);
  const pixels = await admin
    .locator(".assetLabel img")
    .evaluate(async (img) => {
      await img.decode();
      const canvas = document.createElement("canvas");
      canvas.width = canvas.height = 420;
      const ctx = canvas.getContext("2d");
      ctx.drawImage(img, 0, 0, 420, 420);
      return [...ctx.getImageData(0, 0, 420, 420).data];
    });
  const link = jsQR(new Uint8ClampedArray(pixels), 420, 420).data;
  expect(link).toEqual(
    new URL("/my/orders/new?asset=" + code, admin.url()).href,
  );
  await user.goto(link);
  await login(user, "student01");
  await expect(user.locator(".assetLookup")).toContainText("实验楼水槽");
  await expect(user.locator(".assetLookup")).toContainText("206");
  expect((await user.request.get("/api/admin/assets")).status()).toBe(403);
  expect((await user.request.get("/api/docs")).status()).toBe(403);
  const image = "../database/fixtures/sink.jpg";
  await post(
    user,
    "repair_orders",
    {
      multipart: {
        requestId: crypto.randomUUID(),
        building: "闵行·第四教学楼",
        room: "207",
        category: "水暖",
        assetCode: code,
        description: "楼内水龙头持续滴水",
        image: {
          name: "sink.jpg",
          mimeType: "image/jpeg",
          buffer: readFileSync(image),
        },
      },
    },
    409,
  );
  await user.getByPlaceholder(/请描述/).fill("水槽下方连接处漏水");
  await user.locator("input[type=file]").setInputFiles(image);
  await user.getByText("提交工单").click();
  await expect(user.locator(".assetRef")).toContainText(code);
  const path = "repair_orders/" + user.url().split("/").pop() + "/";
  await post(admin, path + "assign", { data: { version: 0, assigneeId: 3 } });
  await post(admin, path + "accept", { data: { version: 1 } });
  await post(admin, path + "complete", {
    data: {
      version: 2,
      resultDesc: "更换连接软管并试水",
      materials: [{ materialId: 3, quantity: 1 }],
    },
  });
  await post(user, path + "rework", {
    data: { version: 3, content: "放水时仍有滴水" },
  });
  await admin.getByLabel("刷新设备").click();
  await expect(admin.locator(".repair")).toHaveCount(2);
  await expect(admin.locator(".historyHead")).toContainText("12.00");
  await admin.getByText("编辑档案").click();
  await dialog.getByLabel("状态").selectOption("PAUSED");
  await dialog.getByText("保存档案").click();
  await expect(admin.locator(".assetPanel")).toContainText("暂不接受扫码报修");
  expect((await user.request.get("/api/assets/" + code)).status()).toBe(404);
  await expect(admin.locator(".repair")).toHaveCount(2);
  for (const path of ["docs", "ops/health", "swagger-ui.html"]) {
    expect((await admin.request.get("/api/" + path)).status()).toBe(200);
  }
  await Promise.all([admin.close(), user.close()]);
});
