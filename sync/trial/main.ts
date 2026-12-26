/** `pnpm --filter @collab/sync trial <part>`. Needs a Redis at TRIAL_REDIS_URL. */
import { converge } from "./converge.js";
import { hooks } from "./hooks.js";
import { join, kill, orphans, redisDown } from "./kill.js";
import { backlog, load, sizes } from "./load.js";
import { report } from "./report.js";

const [part = "hooks", argument, count] = process.argv.slice(2);
const fanOut = argument === "extension" ? "extension" : "stream";

switch (part) {
  case "hooks":
    await hooks(fanOut);
    break;
  case "kill":
    await kill(Number(count ?? 100), { fanOut });
    await kill(8, { fanOut, log: false });
    await orphans(fanOut);
    break;
  case "join":
    await join({ fanOut, loadFirst: "log" });
    await join({ fanOut, loadFirst: "snapshot" });
    break;
  case "redis":
    await redisDown(fanOut);
    break;
  case "converge":
    await converge(Number(count ?? 100), fanOut);
    break;
  case "load":
    await load(fanOut, {
      sticky: count === "sticky",
      viewers: count === "viewers" ? 100 : 0,
      debounceMs: count === "often" ? 2_000 : 10_000,
    });
    break;
  case "sizes":
    await sizes();
    await backlog();
    break;
  default:
    throw new Error(`Unknown part: ${part}`);
}
process.exit(report.failures() > 0 ? 1 : 0);
