import { WebSocket } from "ws";

/** STOMP over a WebSocket, as the web app does it, but light enough to have hundreds of them. */
export class Connection {
  private readonly socket: WebSocket;
  private readonly heartbeat: NodeJS.Timeout;
  private subscriptions = 0;

  private constructor(
    url: string,
    origin: string,
    private readonly onMessage: (destination: string, body: string) => void,
    onEnd: (why: string) => void,
  ) {
    this.socket = new WebSocket(url, { origin, perMessageDeflate: false });
    this.socket.on("close", (code, reason) => {
      clearInterval(this.heartbeat);
      onEnd(`${code} ${reason.toString()}`.trim());
    });
    this.socket.on("error", () => undefined); // a close follows
    this.heartbeat = setInterval(() => {
      if (this.socket.readyState === WebSocket.OPEN) this.socket.send("\n");
    }, 10_000);
  }

  static open(
    url: string,
    origin: string,
    token: string,
    onMessage: (destination: string, body: string) => void,
    onEnd: (why: string) => void,
  ): Promise<Connection> {
    return new Promise((resolve, reject) => {
      const it = new Connection(url, origin, onMessage, (why) => {
        reject(new Error(why));
        onEnd(why);
      });
      it.socket.on("open", () => {
        it.frame("CONNECT", { "accept-version": "1.2", "heart-beat": "10000,10000" }, "", {
          Authorization: `Bearer ${token}`,
        });
      });
      it.socket.on("message", (data) => {
        const frame = (data as Buffer).toString();
        if (frame.startsWith("MESSAGE")) it.message(frame);
        else if (frame.startsWith("CONNECTED")) resolve(it);
        else if (frame.startsWith("ERROR")) onEnd(/message:(.*)/.exec(frame)?.[1] ?? "ERROR");
      });
    });
  }

  subscribe(destination: string) {
    this.frame("SUBSCRIBE", { id: `s${this.subscriptions++}`, destination });
  }

  send(destination: string, body: object) {
    this.frame("SEND", { destination, "content-type": "application/json" }, JSON.stringify(body));
  }

  close() {
    this.socket.close();
  }

  private message(frame: string) {
    const headersEnd = frame.indexOf("\n\n");
    const start = frame.indexOf("\ndestination:") + "\ndestination:".length;
    const destination = frame.slice(start, frame.indexOf("\n", start));
    this.onMessage(destination, frame.slice(headersEnd + 2, frame.lastIndexOf("\0")));
  }

  private frame(command: string, headers: object, body = "", more: object = {}) {
    if (this.socket.readyState !== WebSocket.OPEN) return;
    const lines = Object.entries({ ...headers, ...more }).map(([key, value]) => `${key}:${value}`);
    this.socket.send(`${command}\n${lines.join("\n")}\n\n${body}\0`);
  }
}
