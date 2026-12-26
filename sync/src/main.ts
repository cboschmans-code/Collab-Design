import { pino } from "pino";
import { connectThroughSentinel } from "./adapters/redis.js";
import { loadConfig } from "./config.js";
import { startSync } from "./service.js";

const config = loadConfig(process.env);
const log = pino({ level: config.LOG_LEVEL });

process.on("unhandledRejection", (error) => {
  log.error({ error: String(error) }, "unhandled rejection");
});

const service = await startSync(config, connectThroughSentinel(config), log);
log.info({ port: service.port }, "canvas sync listening");

let stopping = false;
for (const signal of ["SIGTERM", "SIGINT"] as const) {
  process.on(signal, () => {
    if (stopping) return;
    stopping = true;
    log.info({ signal }, "shutting down");
    void service.stop().then(() => process.exit(0));
  });
}
