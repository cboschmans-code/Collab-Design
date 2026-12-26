import { z } from "zod";

const schema = z.object({
  PORT: z.coerce.number().int().min(0).default(8080),
  LOG_LEVEL: z.enum(["trace", "debug", "info", "warn", "error"]).default("info"),
  MAX_MESSAGE_BYTES: z.coerce.number().int().positive().default(10_485_760),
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
