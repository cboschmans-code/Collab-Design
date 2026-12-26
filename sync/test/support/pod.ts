/** One sync pod as a process of its own, so that a test can kill it. */
import { type PodOptions, startPod } from "./pods.js";

const { canvasUrl, options } = JSON.parse(process.env["POD"] ?? "{}") as {
  canvasUrl: string;
  options: Required<PodOptions>;
};
const { port } = await startPod(canvasUrl, options);
process.send?.({ port });
