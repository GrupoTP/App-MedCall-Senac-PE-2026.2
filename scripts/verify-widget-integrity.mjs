// Downloads the pinned AccessAbility Widget and checks that its sha384 is the one in
// medcall/client/accessability-widget.integrity. Run it after changing the version file.
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const read = (relative) => readFileSync(join(root, relative), "utf8").trim();

const version = read("medcall/client/accessability-widget.version");
const expected = read("medcall/client/accessability-widget.integrity");
if (!/^\d+\.\d+\.\d+$/.test(version)) {
  console.error("version file", version);
  process.exit(1);
}
const url = `https://cdn.jsdelivr.net/npm/@thaynabds/accessability-widget@${version}/src/accessability-widget.js`;
const response = await fetch(url, { redirect: "error" });
if (!response.ok) {
  console.error(`${url} answered ${response.status}`);
  process.exit(1);
}
const body = Buffer.from(await response.arrayBuffer());
const actual = "sha384-" + createHash("sha384").update(body).digest("base64");
if (actual !== expected) {
  console.error(`hash mismatch for ${url}\n  file:   ${expected}\n  served: ${actual}`);
  process.exit(1);
}
const tampered = "sha384-" + createHash("sha384").update(Buffer.concat([body, Buffer.from("\n")])).digest("base64");
if (tampered === expected) {
  console.error("negative control failed");
  process.exit(1);
}
console.log("widget integrity verification passed");
