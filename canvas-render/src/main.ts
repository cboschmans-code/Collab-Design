import { pino } from "pino";
import { loadConfig } from "./config.js";
import { HttpServer } from "./http.js";
import { Renderer } from "./renderer.js";

const config = loadConfig(process.env);
const log = pino({ level: config.LOG_LEVEL });

process.on("unhandledRejection", (error) => {
  log.error({ error: String(error) }, "unhandled rejection");
});

const renderer = await Renderer.start(config, log);
const server = new HttpServer(renderer, config, log);
log.info({ port: await server.listen() }, "canvas-render listening");

let isStopping = false;
for (const signal of ["SIGTERM", "SIGINT"] as const) {
  process.on(signal, () => {
    if (isStopping) return;
    isStopping = true;
    log.info({ signal }, "shutting down");
    void server
      .close()
      .then(() => renderer.close())
      .then(() => process.exit(0));
  });
}
