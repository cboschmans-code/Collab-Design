// Generates TypeScript types from the public OpenAPI specs. canvas-internal.yaml is left out:
// the browser never calls it.
import { mkdir, writeFile } from "node:fs/promises";
import openapiTS, { astToString } from "openapi-typescript";

const specs = ["auth", "messaging", "canvas", "assets", "worker"];
const output = new URL("./src/generated/", import.meta.url);

await mkdir(output, { recursive: true });
await Promise.all(
  specs.map(async (spec) => {
    const ast = await openapiTS(new URL(`../../contracts/openapi/${spec}.yaml`, import.meta.url));
    await writeFile(new URL(`${spec}.ts`, output), astToString(ast));
  }),
);
