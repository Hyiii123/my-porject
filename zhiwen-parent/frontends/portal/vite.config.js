// 项目配置页面
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import svgLoader from 'vite-svg-loader';
import vueJsx from '@vitejs/plugin-vue-jsx';
import path from 'path';
import fs from 'fs';

const CWD = process.cwd();

// 数据库中的演示数据使用 /src/assets/... 形式保存资源地址。
// Vite 只会打包被 import 的资源，因此生产构建时额外复制静态资源目录，
// 保证这些动态地址在 Nginx/静态服务器上仍然可访问。
const copySourceAssets = () => ({
  name: 'copy-source-assets',
  closeBundle() {
    const source = path.resolve(CWD, 'src/assets');
    const target = path.resolve(CWD, 'dist/src/assets');
    if (fs.existsSync(source)) {
      fs.cpSync(source, target, { recursive: true });
    }
  },
});

// pnpm 严格依赖隔离下，@zhiwen/shared 源码目录内的 peerDependency(axios)
// 需委托回 portal 入口走 Vite 标准浏览器解析，避免目录 alias 绕过 package.json browser 字段
const resolveSharedPeerDeps = () => {
  const sharedDir = path.resolve(__dirname, '../packages/shared').toLowerCase();
  const portalImporter = path.resolve(__dirname, './src/main.js');
  return {
    name: 'resolve-shared-peer-deps',
    resolveId(source, importer, options) {
      if (
        source === 'axios' &&
        importer &&
        path.resolve(importer).toLowerCase().startsWith(sharedDir)
      ) {
        return this.resolve(source, portalImporter, { ...options, skipSelf: true });
      }
      return null;
    },
  };
};

//配置参考 https://vitejs.dev/config/
export default defineConfig((mode) => {
  // const { VITE_BASE_URL } = loadEnv(mode, CWD);
  return {
    base: '/',
    resolve: {
      alias: {
        '@': path.resolve(__dirname, './src'),
        '@zhiwen/shared': path.resolve(__dirname, '../packages/shared/src'),
      },
    },
    plugins: [
      resolveSharedPeerDeps(),
      vue(),
      vueJsx(),
      svgLoader(),
      copySourceAssets()
    ],
    server: {
      port: 18081,
      host: '0.0.0.0',
      proxy: {
        '/img-tx': {
          target: process.env.VITE_IMG_TARGET || 'http://www.zhiwen.com/',
          changeOrigin: true,
        },
        '/cs': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/ts': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/ls': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/es': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/as': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/fs': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/ws': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
          ws: true,
        },
        '/pixel': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
        '/api': {
          target: process.env.VITE_PROXY_TARGET || 'http://localhost:8080',
          changeOrigin: true,
        },
      }
    },
    build: {
      chunkSizeWarningLimit: 1500,
      rollupOptions: {
        output: {
          manualChunks(id) {
            if (id.includes('node_modules')) {
              if (id.includes('element-plus') || id.includes('@element-plus')) {
                return 'vendor-element';
              }
              if (id.includes('vue') || id.includes('pinia') || id.includes('@vue')) {
                return 'vendor-vue';
              }
              if (id.includes('three')) {
                return 'vendor-three';
              }
              if (id.includes('moment') || id.includes('nprogress') || id.includes('axios')) {
                return 'vendor-libs';
              }
              return 'vendor-common';
            }
          },
        },
      },
    },
  }
})
