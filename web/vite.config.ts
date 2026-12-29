import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
export default defineConfig({
  plugins: [vue()],
  build: {
    rollupOptions: {
      output: { entryFileNames: "app.js", assetFileNames: "app[extname]" },
    },
  },
  server: {
    proxy: {
      "/api": "http://127.0.0.1:10086",
      "/image": "http://127.0.0.1:10086",
    },
  },
});
