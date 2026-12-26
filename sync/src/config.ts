import { z } from "zod";

const number = (value: number) => z.coerce.number().int().positive().default(value);

/** `sentinel-1:26379,sentinel-2:26379`. */
const sentinels = z.string().transform((value, context) =>
  value.split(",").map((it) => {
    const [host, port = "26379"] = it.trim().split(":");
    if (!host || !/^\d+$/.test(port)) context.addIssue(`Not host:port: ${it}`);
    return { host: host ?? "", port: Number(port) };
  }),
);

const schema = z.object({
  /** Whether telemetry goes to the collector. Its address is in OTEL_EXPORTER_OTLP_ENDPOINT. */
  COLLAB_OTLP_ENABLED: z.stringbool().default(false),
  OTEL_SERVICE_NAME: z.string().min(1).default("canvas-sync"),
  PORT: z.coerce.number().int().min(0).default(8080),
  LOG_LEVEL: z.enum(["trace", "debug", "info", "warn", "error"]).default("info"),
  /** Access tokens carry this address, followed by /api/v1/auth, as their issuer. */
  COLLAB_PUBLIC_URL: z.url(),
  CANVAS_API_URL: z.url().default("http://collab-app:8080"),
  CANVAS_API_TIMEOUT_MS: number(3_000),
  AUTH_JWKS_URL: z.url(),
  AUTH_TOKEN_URL: z.url(),
  SYNC_CLIENT_ID: z.string().min(1),
  SYNC_CLIENT_SECRET: z.string().min(1),
  REDIS_SENTINELS: sentinels,
  REDIS_MASTER: z.string().min(1),
  REDIS_PASSWORD: z.string().optional(),
  SNAPSHOT_DEBOUNCE_MS: number(10_000),
  SNAPSHOT_MAX_DEBOUNCE_MS: number(30_000),
  STREAM_FORCE_ENTRIES: number(5_000),
  STREAM_FORCE_BYTES: number(5_242_880),
  MAX_EDITORS: number(25),
  MAX_VIEWERS: number(100),
  MAX_MESSAGE_BYTES: number(10_485_760),
  MAX_LOADED_DOCUMENTS: number(400),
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
