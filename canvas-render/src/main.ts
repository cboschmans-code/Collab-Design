import { loadConfig } from "./config.js";
import { start } from "./start.js";

const service = await start(loadConfig(process.env));
const { log } = service.telemetry;
log.info({ port: service.port }, "canvas-render listening");

process.on("unhandledRejection", (error) => {
  log.error({ error: String(error) }, "unhandled rejection");
});

let isStopping = false;
for (const signal of ["SIGTERM", "SIGINT"] as const) {
  process.on(signal, () => {
    if (isStopping) return;
    isStopping = true;
    log.info({ signal }, "shutting down");
    void service.stop().then(() => process.exit(0));
  });
}
