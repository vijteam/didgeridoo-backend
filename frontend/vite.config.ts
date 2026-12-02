import { defineConfig, loadEnv } from "vite";
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, ".", "DIDGERIDOO_");
  const proxy = {
    "/api": {
      target: env.DIDGERIDOO_BACKEND || "http://localhost:8080",
      changeOrigin: true,
    },
  };
  return { server: { proxy }, preview: { proxy } };
});
