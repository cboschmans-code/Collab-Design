import { z } from "zod";
import type { ControlMessage, Logger } from "../application/ports.js";
import { PREFIX, type RedisSubscriptions } from "./redis.js";

const id = z.string();

/** The channels of the Canvas module doc and the shared contracts doc. */
const CHANNELS: Record<string, z.ZodType<ControlMessage>> = {
  "canvas:permissions-changed": z
    .object({ documentId: id, userIds: z.array(id).nullable() })
    .transform((it) => ({ type: "permissions-changed" as const, ...it })),
  "auth:access-changed": z
    .object({ userId: id.nullable(), workspaceId: id })
    .transform((it) => ({ type: "access-changed" as const, ...it })),
  "canvas:document-events": z
    .object({ type: z.string(), documentId: id, data: z.record(z.string(), z.unknown()) })
    .transform(({ type, ...it }) => ({ type: "document-event" as const, event: type, ...it })),
  "canvas:collab-flag-changed": z
    .object({ workspaceId: id, enabled: z.boolean() })
    .transform((it) => ({ type: "collaboration-changed" as const, ...it })),
};

export function listenForControl(
  subscriptions: RedisSubscriptions,
  logger: Logger,
  handler: (message: ControlMessage) => void,
): void {
  for (const [name, schema] of Object.entries(CHANNELS)) {
    subscriptions.always(PREFIX + name, (message) => {
      const parsed = schema.safeParse(JSON.parse(message.toString()));
      if (parsed.success) handler(parsed.data);
      else logger.error({ channel: name }, "cannot read a control message");
    });
  }
}
