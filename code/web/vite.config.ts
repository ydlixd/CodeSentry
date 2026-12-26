import { mkdirSync } from 'node:fs';
import { fileURLToPath, URL } from 'node:url';
import { defineConfig, loadEnv } from 'vite';
import vue from '@vitejs/plugin-vue';

/**
 * Windows 下 esbuild 处理大 chunk 时会写临时文件，若系统 TEMP 目录被安全软件/沙箱限制，
 * 删除临时文件会报 Access is denied。统一把构建临时目录收敛到工程内，保证 npm run build 稳定。
 */
const buildTempDir = fileURLToPath(new URL('./.tmp', import.meta.url));
mkdirSync(buildTempDir, { recursive: true });
if (process.platform === 'win32') {
  process.env.TEMP = buildTempDir;
  process.env.TMP = buildTempDir;
}

/** Vite 构建配置：开发期 /api 代理到后端，构建产物输出 dist。 */
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  return {
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      // 默认只监听本机回环地址，避免把开发代理暴露到局域网。
      host: env.VITE_DEV_HOST || '127.0.0.1',
      port: 5173,
      proxy: {
        '/api': {
          target: env.VITE_API_PROXY || 'http://127.0.0.1:18081',
          changeOrigin: true
        }
      }
    },
    build: {
      outDir: 'dist',
      sourcemap: false,
      chunkSizeWarningLimit: 1600,
      rollupOptions: {
        output: {
          manualChunks: {
            vue: ['vue', 'vue-router', 'pinia'],
            arco: ['@arco-design/web-vue']
          }
        }
      }
    }
  };
});
