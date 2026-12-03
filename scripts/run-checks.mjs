// Runs every scripts/verify-*.mjs as one test case and writes build/check-results/TEST-checks.xml
// (JUnit), so the record counts them next to the Gradle suite. Exits 1 if any check fails.
import { spawnSync } from "node:child_process";
import { mkdirSync, readdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const repo = fileURLToPath(new URL("..", import.meta.url));
const scripts = readdirSync(join(repo, "scripts"))
  .filter((name) => /^verify-[a-z0-9-]+\.mjs$/.test(name))
  .sort();

const esc = (s) =>
  s.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;").replaceAll('"', "&quot;");

const cases = [];
for (const name of scripts) {
  const started = Date.now();
  const run = spawnSync(process.execPath, [join("scripts", name)], {
    cwd: repo,
    encoding: "utf8",
    timeout: 5 * 60 * 1000,
  });
  const output = `${run.stdout ?? ""}${run.stderr ?? ""}`.trim();
  const passed = run.status === 0;
  cases.push({ name, passed, seconds: (Date.now() - started) / 1000, output });
  console.log(`${passed ? "ok" : "FAILED"} - ${name}${passed ? "" : `\n${output}`}`);
}

const failures = cases.filter((c) => !c.passed).length;
const xml = [
  '<?xml version="1.0" encoding="UTF-8"?>',
  `<testsuite name="scripts/verify-*.mjs" tests="${cases.length}" failures="${failures}" errors="0" skipped="0">`,
  ...cases.map((c) =>
    c.passed
      ? `  <testcase classname="checks" name="${esc(c.name)}" time="${c.seconds.toFixed(3)}"/>`
      : `  <testcase classname="checks" name="${esc(c.name)}" time="${c.seconds.toFixed(3)}"><failure message="${esc(c.output.split("\n").slice(-3).join(" | ").slice(0, 500))}"/></testcase>`,
  ),
  "</testsuite>",
  "",
].join("\n");
mkdirSync(join(repo, "build/check-results"), { recursive: true });
writeFileSync(join(repo, "build/check-results/TEST-checks.xml"), xml);

console.log(`checks: ${cases.length - failures} of ${cases.length} passed`);
if (cases.length === 0 || failures > 0) process.exit(1);
