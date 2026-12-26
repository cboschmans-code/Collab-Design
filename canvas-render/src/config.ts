import { fileURLToPath } from "node:url";
import { z } from "zod";

const number = (value: number) => z.coerce.number().int().positive().default(value);

const schema = z.object({
  /** Whether telemetry goes to the collector. Its address is in OTEL_EXPORTER_OTLP_ENDPOINT. */
  COLLAB_OTLP_ENABLED: z.stringbool().default(false),
  OTEL_SERVICE_NAME: z.string().min(1).default("canvas-render"),
  PORT: z.coerce.number().int().min(0).default(8080),
  LOG_LEVEL: z.enum(["trace", "debug", "info", "warn", "error"]).default("info"),
  /** Pictures are only read from here. */
  S3_ENDPOINT: z.url(),
  /** How many canvases are drawn at the same time. */
  RENDER_PAGES: number(2),
  /** How many may wait for their turn. */
  RENDER_QUEUE: number(20),
  RENDER_TIMEOUT_MS: number(30_000),
  /** A state of 20 MB as base64, with the addresses of its pictures. */
  MAX_REQUEST_BYTES: number(36_700_160),
  /** The page that draws, built from web/render. */
  PAGE_DIR: z.string().default(fileURLToPath(new URL("../page", import.meta.url))),
});

export type Config = z.infer<typeof schema>;

/** Reads the environment. Add a variable here together with the code that uses it. */
export function loadConfig(env: NodeJS.ProcessEnv): Config {
  const result = schema.safeParse(env);
  if (!result.success) {
    throw new Error(`Invalid configuration:\n${z.prettifyError(result.error)}`);
  }
  return result.data;
}
