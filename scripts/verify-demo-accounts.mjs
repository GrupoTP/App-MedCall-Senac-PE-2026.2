// The test accounts published at the top of the three READMEs are the ones the demo seed creates,
// and the server protects exactly that email domain (DemoAccess.kt).
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const read = (relative) => readFileSync(join(root, relative), "utf8");

const accounts = [
  ["teste@medcall.grupotp.polyclub.com.br", "MedCall2026"],
  ["medcall@demo.medcall.dev", "medcall-demo"],
  ["admin.boavista@demo.medcall.dev", "medcall-demo"],
  ["recepcao.boavista@demo.medcall.dev", "medcall-demo"],
  ["admin.derby@demo.medcall.dev", "medcall-demo"],
  ["recepcao.derby@demo.medcall.dev", "medcall-demo"],
  ["admin.manaus@demo.medcall.dev", "medcall-demo"],
  ["recepcao.manaus@demo.medcall.dev", "medcall-demo"],
];
const readmes = {
  "README.md": "## Contas para teste",
  "README.en.md": "## Test accounts",
  "README.es.md": "## Cuentas de prueba",
};

function missingRows(text, heading) {
  const start = text.indexOf(heading);
  if (start < 0) return [`section ${heading}`];
  const next = text.indexOf("\n## ", start + heading.length);
  const section = text.slice(start, next < 0 ? undefined : next);
  return accounts
    .filter(([user, password]) => !section.split("\n").some((line) => line.includes(`\`${user}\``) && line.includes(`\`${password}\``)))
    .map(([user]) => user);
}

const problems = [];
for (const [file, heading] of Object.entries(readmes)) {
  const text = read(file);
  for (const item of missingRows(text, heading)) problems.push(`${file}: ${item}`);
  if (!text.includes("https://medcall.grupotp.polyclub.com.br/admin/")) problems.push(`${file}: admin link`);
}

// Negative control: the same README without the clinic admin row must fail.
const sample = read("README.md");
const planted = sample.replace(/^.*`admin\.boavista@demo\.medcall\.dev`.*$/m, "");
if (missingRows(planted, readmes["README.md"]).length === 0) problems.push("negative control accepted a missing row");

const access = read("medcall/server/src/main/kotlin/grupotp/medcall/server/security/DemoAccess.kt");
if (!access.includes('const val DEMO_EMAIL_DOMAIN = "@demo.medcall.dev"')) problems.push("DemoAccess.kt domain");
const seed = read("medcall/server/src/main/kotlin/grupotp/medcall/server/database/DemoSeed.kt");
if (!seed.includes('"medcall@demo.medcall.dev"') || !seed.includes('"admin.$slug@demo.medcall.dev"') || !seed.includes('"recepcao.$slug@demo.medcall.dev"')) {
  problems.push("DemoSeed.kt does not create the published staff accounts");
}

// The module README lists the same accounts.
const moduleReadme = read("medcall/README.md");
for (const [user, password] of accounts) {
  if (!moduleReadme.split("\n").some((line) => line.includes(`\`${user}\``) && line.includes(`\`${password}\``))) {
    problems.push(`medcall/README.md: ${user}`);
  }
}

if (problems.length > 0) {
  console.error(problems.join("\n"));
  process.exit(1);
}
console.log("demo accounts verification passed");
