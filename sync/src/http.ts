import type { Hocuspocus } from "@hocuspocus/server";
import { once } from "node:events";
import {
  createServer,
  type IncomingMessage,
  type RequestListener,
  type ServerResponse,
} from "node:http";
import type { AddressInfo } from "node:net";
import { type WebSocket, WebSocketServer } from "ws";
import { CloseCode } from "./domain/closeCodes.js";
import type { Context } from "./hocuspocus/rooms.js";

const PATH = "/ws/canvas";
/** Hocuspocus closes a connection that is silent for a minute. Pongs count. */
const PING_MS = 25_000;

export interface HttpOptions {
  port: number;
  maxMessageBytes: number;
  /** What keeps this pod from taking new connections. Empty when it is ready. */
  problems(): string[];
  /** Answers /metrics, when there is no collector to send them to. */
  metrics: RequestListener | null;
}

/**
 * Our own server instead of the one of Hocuspocus, which gives hooks no access to the socket. We
 * need that to close it with a code that tells the client what to do.
 */
export class HttpServer {
  private readonly server = createServer((request, response) => this.answer(request, response));
  private readonly sockets: WebSocketServer;
  private readonly pings: NodeJS.Timeout;
  private stopping = false;

  constructor(
    private readonly hocuspocus: Hocuspocus<Context>,
    private readonly options: HttpOptions,
  ) {
    this.sockets = new WebSocketServer({ noServer: true, maxPayload: options.maxMessageBytes });
    this.server.on("upgrade", (request, socket, head) => {
      const [path] = (request.url ?? "").split("?");
      if (path !== PATH || this.stopping) {
        const status = path === PATH ? "503 Service Unavailable" : "404 Not Found";
        socket.end(`HTTP/1.1 ${status}\r\nConnection: close\r\n\r\n`);
        return;
      }
      this.sockets.handleUpgrade(request, socket, head, (it) => this.accept(it, request));
    });
    this.pings = setInterval(() => {
      for (const it of this.sockets.clients) it.ping();
    }, PING_MS);
  }

  async listen(): Promise<number> {
    this.server.listen(this.options.port);
    await once(this.server, "listening");
    return (this.server.address() as AddressInfo).port;
  }

  /** The clients connect again, to another pod. */
  closeSockets(): void {
    this.stopping = true;
    clearInterval(this.pings);
    for (const it of this.sockets.clients) {
      it.close(CloseCode.ServerRestarting, String(CloseCode.ServerRestarting));
    }
  }

  close(): void {
    for (const it of this.sockets.clients) it.terminate();
    this.server.close();
    this.server.closeAllConnections();
  }

  private accept(socket: WebSocket, request: IncomingMessage) {
    socket.setMaxListeners(0); // one for each document that is open on it
    const connection = this.hocuspocus.handleConnection(
      socket,
      new Request(new URL(request.url ?? "/", "http://sync")),
      { socket } as Context,
    );
    socket.on("message", (data: Buffer) => connection.handleMessage(data));
    socket.on("pong", () => connection.touch());
    socket.on("close", (code, reason) =>
      connection.handleClose({ code, reason: reason.toString() }),
    );
    // It closes by itself, such as with 1009 after a message that is too big.
    socket.on("error", () => undefined);
  }

  private answer(request: IncomingMessage, response: ServerResponse) {
    if (request.url === "/healthz") {
      response.writeHead(200).end("ok");
    } else if (request.url === "/readyz") {
      const problems = this.stopping ? ["stopping"] : this.options.problems();
      response.writeHead(problems.length > 0 ? 503 : 200).end(problems.join("\n") || "ok");
    } else if (request.url === "/metrics" && this.options.metrics) {
      this.options.metrics(request, response);
    } else {
      response.writeHead(404).end();
    }
  }
}
