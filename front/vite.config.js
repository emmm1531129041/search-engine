import { defineConfig, loadEnv } from "vite";

/**
 * 创建访问 Java 搜索接口的代理配置。
 * 浏览器只访问 3000 端口，由 Vite 转发请求，因此不要求后端额外配置 CORS。
 */
function createSearchProxy(target) {
  return {
    "/api/search": {
      target,
      changeOrigin: true,
      rewrite: (path) => path.replace(/^\/api/, ""),
    },
  };
}

export default defineConfig(({ mode }) => {
  const environment = loadEnv(mode, process.cwd(), "");
  const backendOrigin = environment.BACKEND_ORIGIN || "http://localhost:8081";
  const proxy = createSearchProxy(backendOrigin);

  return {
    server: {
      host: "0.0.0.0",
      port: 3000,
      strictPort: true,
      proxy,
    },
    preview: {
      host: "0.0.0.0",
      port: 3000,
      strictPort: true,
      proxy,
    },
  };
});
