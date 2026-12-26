/** What the service worker tells the page after a click on a notification. */
export interface OpenLink {
  type: "open-link";
  link: string;
}

/** A path of this app, and not of another site. */
export function isAppPath(link: unknown): link is string {
  return typeof link === "string" && /^\/(?![/\\])/.test(link);
}

/** The browser wants something to show for every push, also one that we do not understand. */
export function readPush(text: string | undefined): { title: string; body: string; link: string } {
  let push: { title?: unknown; body?: unknown; link?: unknown } = {};
  try {
    push = (JSON.parse(text ?? "") ?? {}) as typeof push;
  } catch {
    // Shown as something new, without details.
  }
  return {
    title: typeof push.title === "string" && push.title ? push.title : "Something new in Collab",
    body: typeof push.body === "string" ? push.body : "",
    link: isAppPath(push.link) ? push.link : "/",
  };
}
