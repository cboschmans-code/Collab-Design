import type { Logger } from "pino";
import { type Browser, chromium } from "playwright-core";
import type { Config } from "./config.js";
import { browserEnds, observe } from "./metrics.js";
import { Refusal } from "./refusal.js";
import type { RenderRequest } from "./request.js";
import { ORIGIN, Site } from "./site.js";
import { Slots } from "./slots.js";

const ARGUMENTS = [
  // There is no graphics card, so WebGL is calculated.
  "--use-angle=swiftshader",
  "--enable-unsafe-swiftshader",
  // In a container /dev/shm has only 64 MB.
  "--disable-dev-shm-usage",
];
/** A page that hangs may not close either. */
const CLOSE_MS = 5_000;

/** Draws canvases with the code of the web app, in a browser without a window. */
export class Renderer {
  readonly #slots: Slots;
  #browser: Promise<Browser> | null = null;
  #isReady = false;
  #isClosing = false;
  readonly #stopObserving: () => void;

  private constructor(
    private readonly config: Config,
    private readonly site: Site,
    private readonly log: Logger,
  ) {
    this.#slots = new Slots(config.RENDER_PAGES, config.RENDER_QUEUE);
    this.#stopObserving = observe(() => ({
      drawing: this.#slots.used,
      waiting: this.#slots.waiting,
    }));
  }

  static async start(config: Config, log: Logger): Promise<Renderer> {
    const renderer = new Renderer(config, await Site.read(config.PAGE_DIR), log);
    await renderer.#open();
    return renderer;
  }

  get isReady() {
    return this.#isReady;
  }

  /** @param caller aborts when nobody waits for the answer any more */
  render(request: RenderRequest, caller: AbortSignal): Promise<Buffer> {
    return this.#slots.use(caller, async () => {
      const timeout = AbortSignal.timeout(this.config.RENDER_TIMEOUT_MS);
      try {
        return await this.#draw(request, AbortSignal.any([caller, timeout]));
      } catch (error) {
        throw timeout.aborted ? new Refusal("TIMEOUT") : error;
      }
    });
  }

  async close() {
    this.#isClosing = true;
    this.#stopObserving();
    const browser = await this.#browser?.catch(() => null);
    await browser?.close();
  }

  /** Each canvas gets a new page, so that nothing of one can end up in the picture of another. */
  async #draw(request: RenderRequest, signal: AbortSignal): Promise<Buffer> {
    const browser = await this.#open();
    const context = await browser.newContext({ serviceWorkers: "block", acceptDownloads: false });
    let closing: Promise<void> | null = null;
    const close = () => (closing ??= this.#closeOrKill(browser, () => context.close()));
    // This also ends whatever the page is doing.
    const stop = () => void close();
    signal.addEventListener("abort", stop);
    try {
      signal.throwIfAborted();
      await context.route("**", async (route) => {
        // When the page is closed in the meantime, there is nobody to answer.
        await this.site.answer(route, request, signal).catch(() => undefined);
      });
      const page = await context.newPage();
      page.on("pageerror", (error) => this.log.warn({ error: error.message }, "error in the page"));
      await page.goto(`${ORIGIN}/render.html`);
      const { format, pageId, scale, frame } = request;
      const result = await page.evaluate((job) => globalThis.renderCanvas(job), {
        format,
        pageId,
        scale,
        frame,
      });
      if ("failure" in result) throw new Refusal(result.failure);
      if ("png" in result) return Buffer.from(result.png, "base64");
      const { width, height } = result.paper;
      return await page.pdf({
        width: `${width}px`,
        height: `${height}px`,
        printBackground: true,
        pageRanges: "1",
      });
    } finally {
      signal.removeEventListener("abort", stop);
      await close();
    }
  }

  async #closeOrKill(browser: Browser, close: () => Promise<void>) {
    let timer: NodeJS.Timeout | undefined;
    const late = new Promise<"late">((resolve) => {
      timer = setTimeout(resolve, CLOSE_MS, "late");
    });
    try {
      if ((await Promise.race([close(), late])) === "late") {
        this.log.error("a page does not close, so the browser starts again");
        await browser.close();
      }
    } catch (error) {
      this.log.warn({ error: String(error) }, "could not close a page");
    } finally {
      clearTimeout(timer);
    }
  }

  /** Starts it again after a crash. */
  #open(): Promise<Browser> {
    if (!this.#browser) {
      const starting = chromium.launch({ args: ARGUMENTS });
      this.#browser = starting;
      starting.then(
        (browser) => {
          this.#isReady = true;
          browser.on("disconnected", () => {
            if (!this.#isClosing) browserEnds.add(1);
            if (this.#browser === starting) this.#forget();
          });
        },
        () => this.#forget(),
      );
    }
    return this.#browser;
  }

  #forget() {
    this.#browser = null;
    this.#isReady = false;
  }
}
