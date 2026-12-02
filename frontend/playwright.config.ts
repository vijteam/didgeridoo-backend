import { defineConfig } from "@playwright/test";

const baseURL = "http://127.0.0.1:14178";
export default defineConfig({
  testDir: "./tests",
  use: {
    baseURL,
    channel: process.env.PLAYWRIGHT_CHANNEL,
    timezoneId: "America/Santiago",
  },
  webServer: {
    command:
      "npm run build && npm run preview -- --host 127.0.0.1 --port 14178 --strictPort",
    url: baseURL,
  },
});
