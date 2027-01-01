// 项目配置页面
import { defineConfig, loadEnv } from "vite";
import vue from "@vitejs/plugin-vue";
import svgLoader from "vite-svg-loader";
import vueJsx from "@vitejs/plugin-vue-jsx";
import path from "path";
import fs from "fs";

const CWD = process.cwd();

// 数据库中的演示数据使用 /src/assets/... 形式保存资源地址。
// 动态字符串不会被 Vite 的 import 分析自动收集，生产构建时复制资源目录，
// 确保课程封面、教师头像等地址可以直接访问。
const copySourceAssets = () => ({
  name: "copy-source-assets",
  closeBundle() {
    const source = path.resolve(CWD, "src/assets");
    const target = path.resolve(CWD, "dist/src/assets");
    if (fs.existsSync(source)) {
      fs.cpSync(source, target, { recursive: true });
    }
  },
});

// pnpm 严格依赖隔离下，将 @zhiwen/shared 内的 peerDependency(axios) 委托回应用入口走 Vite 标准浏览器解析
const resolveSharedPeerDeps = () => {
  const appImporter = path.resolve(__dirname, "./src/main.js");
  return {
    name: "resolve-shared-peer-deps",
    enforce: "pre",
    resolveId(source, importer, options) {
      const norm = importer ? importer.replace(/\\/g, "/") : "";
      if (
        source === "axios" &&
        (norm.includes("/packages/shared/") || norm.includes("/@zhiwen/shared/"))
      ) {
        return this.resolve(source, appImporter, { ...options, skipSelf: true });
      }
      return null;
    },
  };
};

//配置参考 https://vitejs.dev/config/
export default defineConfig((mode) => {
  const { VITE_BASE_URL } = loadEnv(mode, CWD);
  return {
    base: "/",
    resolve: {
      alias: {
        "@": path.resolve(__dirname, "./src"),
        "@zhiwen/shared": path.resolve(__dirname, "../packages/shared/src"),
      },
    },
    plugins: [resolveSharedPeerDeps(), vue(), vueJsx(), svgLoader(), copySourceAssets()],
    build: {
      rollupOptions: {
        output: {
          manualChunks(id) {
            if (!id.includes("node_modules")) return;
            if (id.includes("echarts") || id.includes("zrender")) return "vendor-echarts";
            if (id.includes("tinymce")) return "vendor-tinymce";
            if (id.includes("element-plus")) return "vendor-element";
            if (id.includes("/vue/") || id.includes("@vue") || id.includes("vue-router") || id.includes("pinia")) {
              return "vendor-vue";
            }
            if (id.includes("moment") || id.includes("axios") || id.includes("swiper")) return "vendor-utils";
          },
        },
      },
    },
    // server:{
    //   port: 8081
    // }
    server: {
      port: 18081,
      host: "0.0.0.0",
      // proxy: {
      //     '/img-tx': {
      //     target: 'http://wisehub-1312394356.cos.ap-shanghai.myqcloud.com',
      //     // rewrite: (path) => {
      //     //   return path.replace(/^\/img-tx/, '')
      //     // }
      //   },
      // },
      proxy: {
        "/img-tx": {
          target:  'http://www.zhiwen.com/',
          changeOrigin: true,
          // rewrite: (path) => {
          //   return path.replace(/^\/img-tx/, '')
          // }
        },
      },
    },
  };
});
