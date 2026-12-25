import { pino } from "pino";
import { loadConfig } from "./config.js";
import { createServer } from "./server.js";

const config = loadConfig(process.env);
const log = pino({ level: config.LOG_LEVEL });
const server = createServer(config);

await server.listen();
log.info({ port: server.address.port }, "canvas sync listening");

for (const signal of ["SIGTERM", "SIGINT"] as const) {
  process.once(signal, () => {
    log.info({ signal }, "shutting down");
    void server.destroy().then(() => process.exit(0));
  });
}
