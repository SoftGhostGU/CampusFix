import { defineConfig } from "@playwright/test";
import { tmpdir } from "node:os";
import { join } from "node:path";
export default defineConfig({
  testDir: "tests",
  workers: 1,
  timeout: 90000,
  outputDir: join(tmpdir(), "campusfix-browser-check"),
  use: {
    channel: "chrome",
    baseURL: process.env.CAMPUS_URL || "http://127.0.0.1:5173",
    locale: "zh-CN",
    timezoneId: "Asia/Shanghai",
  },
});
