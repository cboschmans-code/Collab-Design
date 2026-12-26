import { z } from "zod";

const schema = z.object({
  apiBaseUrl: z.string().min(1),
  /** A path on our own host, or a whole address. */
  otelEndpoint: z.string().min(1).optional(),
});

export type RuntimeConfig = z.infer<typeof schema>;

/** Settings that differ per environment. Never baked into the build. */
export async function loadConfig(): Promise<RuntimeConfig> {
  const response = await fetch("/config.json", { cache: "no-store" });
  if (!response.ok) throw new Error(`config.json: HTTP ${response.status}`);
  return schema.parse(await response.json());
}
