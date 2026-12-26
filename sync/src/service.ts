import { Hocuspocus } from "@hocuspocus/server";
import { randomBytes } from "node:crypto";
import { createRequire } from "node:module";
import { HttpCanvasApi } from "./adapters/canvasApi.js";
import { JoseTokenVerifier } from "./adapters/joseTokenVerifier.js";
import { type ConnectRedis, RedisSubscriptions } from "./adapters/redis.js";
import { listenForControl } from "./adapters/redisControlBus.js";
import { RedisRelay } from "./adapters/redisRelay.js";
import { RedisSeats } from "./adapters/redisSeats.js";
import { RelayProbe } from "./adapters/relayProbe.js";
import { RedisUpdateLog } from "./adapters/redisUpdateLog.js";
import { Gatekeeper } from "./application/gatekeeper.js";
import type { Logger } from "./application/ports.js";
import { Snapshots } from "./application/snapshots.js";
import type { Config } from "./config.js";
import { AccessExtension, type AccessIntervals } from "./hocuspocus/accessExtension.js";
import { DurabilityExtension } from "./hocuspocus/durabilityExtension.js";
import { PersistenceExtension, type StoreIntervals } from "./hocuspocus/persistenceExtension.js";
import { PresenceExtension } from "./hocuspocus/presenceExtension.js";
import { RelayExtension } from "./hocuspocus/relayExtension.js";
import { type Context, FROM_ELSEWHERE, Rooms } from "./hocuspocus/rooms.js";
import { HttpServer, type HttpOptions } from "./http.js";
import { type Gauges, observe } from "./metrics.js";

export type Intervals = AccessIntervals & StoreIntervals & { probeMs: number };

const INTERVALS: Intervals = {
  tokenCheckMs: 15_000,
  seatRenewalMs: 20_000,
  recheckMs: 5_000,
  sweepMs: 30_000,
  unsavedMs: 60_000,
  rescueMs: 5 * 60_000,
  probeMs: 10_000,
};
const MAX_HEAP_BYTES = 1.5 * 1024 ** 3;
/** Kubernetes waits 45 s. */
const STOP_WITHIN_MS = 30_000;

const { version: yjsVersion } = createRequire(import.meta.url)("yjs/package.json") as {
  version: string;
};

export interface SyncService {
  port: number;
  stop(): Promise<void>;
}

export async function startSync(
  config: Config,
  connectRedis: ConnectRedis,
  logger: Logger,
  options: { intervals?: Partial<Intervals>; metrics?: HttpOptions["metrics"] } = {},
): Promise<SyncService> {
  const intervals = { ...INTERVALS, ...options.intervals };
  const redis = connectRedis();
  redis.on("error", (error: Error) => logger.warn({ error: error.message }, "redis"));
  const subscriptions = new RedisSubscriptions(connectRedis(), logger);
  const podId = randomBytes(8);
  const relay = new RedisRelay(redis, subscriptions, podId);
  const log = new RedisUpdateLog(redis, podId);
  const seats = new RedisSeats(redis);
  const canvas = new HttpCanvasApi(
    {
      url: config.CANVAS_API_URL,
      tokenUrl: config.AUTH_TOKEN_URL,
      clientId: config.SYNC_CLIENT_ID,
      clientSecret: config.SYNC_CLIENT_SECRET,
      timeoutMs: config.CANVAS_API_TIMEOUT_MS,
    },
    logger,
  );
  const issuer = `${config.COLLAB_PUBLIC_URL.replace(/\/$/, "")}/api/v1/auth`;
  const gatekeeper = new Gatekeeper(
    new JoseTokenVerifier(config.AUTH_JWKS_URL, issuer),
    canvas,
    seats,
    { editors: config.MAX_EDITORS, viewers: config.MAX_VIEWERS },
  );
  const snapshots = new Snapshots(canvas, log, yjsVersion, logger, FROM_ELSEWHERE);

  const hocuspocus = new Hocuspocus<Context>({
    name: "canvas-sync",
    quiet: true,
    debounce: config.SNAPSHOT_DEBOUNCE_MS,
    maxDebounce: config.SNAPSHOT_MAX_DEBOUNCE_MS,
    unloadImmediately: false,
    // What someone did offline can be in the queue before we know them.
    maxUnauthenticatedQueueSize: config.MAX_MESSAGE_BYTES * 2,
  });
  const rooms = new Rooms(hocuspocus, relay);
  const persistence = new PersistenceExtension(
    hocuspocus,
    rooms,
    snapshots,
    log,
    logger,
    intervals,
    (documentId, refusal) => access.loadFailed(documentId, refusal),
  );
  const access = new AccessExtension({
    gatekeeper,
    canvas,
    seats,
    snapshots,
    persistence,
    rooms,
    logger,
    yjsVersion,
    maxEditors: config.MAX_EDITORS,
    intervals,
  });
  const forceAfter = { entries: config.STREAM_FORCE_ENTRIES, bytes: config.STREAM_FORCE_BYTES };
  hocuspocus.configure({
    extensions: [
      access,
      new DurabilityExtension(log, snapshots, persistence, forceAfter, logger),
      new PresenceExtension(),
      // Listens to the other pods before the next one reads the log, so that nothing falls between.
      new RelayExtension(relay, snapshots, logger),
      persistence,
    ],
  });
  listenForControl(subscriptions, logger, (message) => access.handle(message));
  subscriptions.whenBack(() => access.recheckEverything());

  const probe = new RelayProbe(log, relay, logger, intervals.probeMs);
  const stopObserving = observe((): Gauges => {
    const documents = rooms.all();
    const connections = documents.flatMap((it) => it.getConnections());
    const watching = connections.filter((it) => it.readOnly).length;
    return {
      editing: connections.length - watching,
      watching,
      documents: documents.length,
      oldestUnsavedMs: Math.max(0, ...documents.map((it) => snapshots.unsavedForMs(it))),
    };
  });

  const http = new HttpServer(hocuspocus, {
    port: config.PORT,
    maxMessageBytes: config.MAX_MESSAGE_BYTES,
    metrics: options.metrics ?? null,
    problems: () => {
      const checks: [name: string, fine: boolean][] = [
        ["redis", redis.status === "ready" && subscriptions.isListening()],
        ["canvas", canvas.isUp()],
        ["documents", hocuspocus.getDocumentsCount() < config.MAX_LOADED_DOCUMENTS],
        ["memory", process.memoryUsage().heapUsed < MAX_HEAP_BYTES],
      ];
      return checks.filter(([, fine]) => !fine).map(([name]) => name);
    },
  });

  return {
    port: await http.listen(),
    stop: async () => {
      http.closeSockets();
      probe.stop();
      const saved = persistence.stop().then(() => hocuspocus.destroy());
      let timer: NodeJS.Timeout | undefined;
      const late = new Promise<"late">((resolve) => {
        timer = setTimeout(() => resolve("late"), STOP_WITHIN_MS);
      });
      if ((await Promise.race([saved, late])) === "late") {
        logger.error({}, "could not store every document in time: the log has the rest");
      }
      clearTimeout(timer);
      stopObserving();
      http.close();
      subscriptions.close();
      redis.disconnect();
    },
  };
}
