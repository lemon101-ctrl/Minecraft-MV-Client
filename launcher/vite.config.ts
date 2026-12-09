import { defineConfig } from "vite";

// Tauri expects a fixed port and no clearing of its own log output.
export default defineConfig({
  clearScreen: false,
  server: { port: 1420, strictPort: true },
  build: { target: "es2021", outDir: "dist", emptyOutDir: true },
});
