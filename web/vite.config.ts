import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { fileURLToPath } from "node:url";
import { VitePWA } from "vite-plugin-pwa";
import { defineConfig } from "vitest/config";

// `pnpm dev` serves the app itself and sends the rest to the local stack's gateway.
const gateway = process.env["COLLAB_GATEWAY"] ?? "http://localhost:8000";

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    VitePWA({
      strategies: "injectManifest",
      srcDir: "src/sw",
      filename: "sw.ts",
      // By src/app/serviceWorker.ts, which also offers new versions.
      injectRegister: false,
      // config.json differs per environment, so it is never cached.
      // Of the fonts only the part for Latin. The browser keeps the others once they are used.
      injectManifest: {
        globPatterns: ["**/*.{js,css,html,svg}", "**/*-latin-wght-normal-*.woff2"],
      },
      manifest: {
        name: "Collab",
        short_name: "Collab",
        display: "standalone",
        theme_color: "#0f172a",
        background_color: "#ffffff",
        icons: [{ src: "/icon.svg", sizes: "any", type: "image/svg+xml", purpose: "any" }],
      },
    }),
  ],
  define: { __RELEASE__: JSON.stringify(process.env["RELEASE"] || "dev") },
  resolve: { alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) } },
  server: {
    port: 5173,
    proxy: {
      "/api": gateway,
      // The app only accepts sockets from its own origin.
      "/ws": { target: gateway, ws: true, headers: { origin: gateway } },
    },
  },
  test: {
    environment: "jsdom",
    include: ["test/**/*.test.{ts,tsx}"],
    setupFiles: "test/setup.ts",
  },
});
