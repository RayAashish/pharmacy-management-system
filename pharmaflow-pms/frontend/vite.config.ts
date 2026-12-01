import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const appTarget = process.env.VITE_APP_TARGET === 'admin' ? 'admin' : 'pharmacy'
const appEntryFile = path.resolve(
  __dirname,
  appTarget === 'admin' ? 'src/AdminApp.tsx' : 'src/PharmacyApp.tsx'
)

function appTargetHtmlPlugin(): Plugin {
  const isAdmin = appTarget === 'admin'
  return {
    name: 'nepalpharma-app-target-html',
    transformIndexHtml(html) {
      if (!isAdmin) return html
      return html
        .replace(
          '<title>NepalPharma — Clinical Pharmacy Management</title>',
          `<title>NepalPharma Control — Enterprise SaaS</title>
    <link rel="manifest" href="/manifest.webmanifest" />
    <meta name="theme-color" content="#0F766E" />
    <meta name="mobile-web-app-capable" content="yes" />
    <meta name="apple-mobile-web-app-capable" content="yes" />
    <meta name="apple-mobile-web-app-status-bar-style" content="black-translucent" />
    <meta name="apple-mobile-web-app-title" content="NepalPharma Control" />
    <link rel="apple-touch-icon" href="/icons/icon-192.png" />`
        )
    },
  }
}

export default defineConfig({
  plugins: [react(), tailwindcss(), appTargetHtmlPlugin()],
  resolve: {
    alias: {
      '@app-target-entry': appEntryFile,
    },
  },
  server: {
    host: true,
    port: 5173,
    allowedHosts: true,
    watch: {
      ignored: ['**/src-tauri/**', '../backend/**'],
    },
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
