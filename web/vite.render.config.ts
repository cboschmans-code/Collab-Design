import { fileURLToPath } from "node:url";
import { defineConfig } from "vite";

const path = (it: string) => fileURLToPath(new URL(it, import.meta.url));

/** The page that canvas-render draws canvases with. It is not part of the web app. */
export default defineConfig({
  root: path("./render"),
  publicDir: false,
  resolve: { alias: { "@": path("./src") } },
  build: {
    outDir: path("./build/render"),
    emptyOutDir: true,
    rolldownOptions: { input: path("./render/render.html") },
  },
});
