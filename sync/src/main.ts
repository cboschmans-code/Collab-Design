import { loadConfig } from "./config.js";
import { start } from "./start.js";

const { service, telemetry } = await start(loadConfig(process.env));
const { log } = telemetry;
log.info({ port: service.port }, "canvas sync listening");

process.on("unhandledRejection", (error) => {
  log.error({ error: String(error) }, "unhandled rejection");
});

let stopping = false;
for (const signal of ["SIGTERM", "SIGINT"] as const) {
  process.on(signal, () => {
    if (stopping) return;
    stopping = true;
    log.info({ signal }, "shutting down");
    void service
      .stop()
      .then(() => telemetry.stop())
      .then(() => process.exit(0));
  });
}
