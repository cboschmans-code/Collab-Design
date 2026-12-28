// Creates the keys of the local stack in deploy/local/secrets, which git ignores. Files that exist
// stay as they are; delete the folder for new keys. Needs nothing but Node.
import { generateKeyPairSync, randomBytes } from "node:crypto";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const folder = fileURLToPath(new URL("./secrets/", import.meta.url));

const newKey = () =>
  generateKeyPairSync("ec", { namedCurve: "P-256" }).privateKey.export({ format: "jwk" });

function signingKeys() {
  const kid = `local-${randomBytes(4).toString("hex")}`;
  const key = { ...newKey(), kid, use: "sig", alg: "ES256", active: true };
  return JSON.stringify({ keys: [key] }, null, 2) + "\n";
}

function appSettings() {
  const vapid = newKey();
  const point = Buffer.concat([
    Buffer.from([4]), // an uncompressed point
    Buffer.from(vapid.x, "base64url"),
    Buffer.from(vapid.y, "base64url"),
  ]);
  return [
    `SESSION_ENCRYPTION_KEY=${randomBytes(32).toString("base64")}`,
    `VAPID_PUBLIC_KEY=${point.toString("base64url")}`,
    `VAPID_PRIVATE_KEY=${vapid.d}`,
    "",
  ].join("\n");
}

function create(name, mode, content) {
  if (existsSync(folder + name)) {
    console.log(`${name} exists already`);
    return;
  }
  writeFileSync(folder + name, content(), { mode });
  console.log(`${name} created`);
}

mkdirSync(folder, { recursive: true });
// The app reads this file in its container, as another user.
create("jwt-signing-keys.json", 0o644, signingKeys);
create("app.env", 0o600, appSettings);
