const ID = /^[0-9a-f]{8}-[0-9a-f-]{27}$/i;

/** Which screen a path is of, without names and ids: `/w/acme/c/019…` is `/w/:slug/c/:id`. */
export function screenOf(path: string): string {
  const parts = path.split("/").map((it) => (ID.test(it) ? ":id" : it));
  if (parts[1] === "w" && parts[2]) parts[2] = ":slug";
  return parts.join("/");
}
