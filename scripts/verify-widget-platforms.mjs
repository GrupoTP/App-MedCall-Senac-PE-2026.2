import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const read = (relative) => readFileSync(join(root, relative), "utf8");

const version = read("medcall/client/accessability-widget.version").trim();
const pin = `accessability-widget@${version}/src/accessability-widget.js`;
const html = read("medcall/client/expo/public/index.html");
const adminHtml = read("medcall/client/admin/src/jsMain/resources/index.html");
const config = read("medcall/client/expo/app.config.js");
const index = read("medcall/client/expo/index.js");
const nativeHost = read("medcall/client/expo/accessability-host.native.js");
const webHost = read("medcall/client/expo/accessability-host.web.js");

function webPinCount(text, widgetVersion) {
  const needle = `accessability-widget@${widgetVersion}/src/accessability-widget.js`;
  return text.split(needle).length - 1;
}

const drifted = html.replaceAll(pin, "accessability-widget@9.9.9/src/accessability-widget.js");
if (webPinCount(drifted, version) === 1) {
  console.error("negative control failed");
  process.exit(1);
}
if (!/^\d+\.\d+\.\d+$/.test(version)) {
  console.error("version file", version);
  process.exit(1);
}
if (html.split(pin).length !== 2) {
  console.error("web index.html does not pin this version once");
  process.exit(1);
}
if (adminHtml.split(pin).length !== 2) {
  console.error("admin index.html does not pin this version once");
  process.exit(1);
}
const driftedAdmin = adminHtml.replaceAll(pin, "accessability-widget@9.9.9/src/accessability-widget.js");
if (webPinCount(driftedAdmin, version) === 1) {
  console.error("admin negative control failed");
  process.exit(1);
}
if (!config.includes("accessability-widget.version") || !config.includes("ios:") || !config.includes("android:")) {
  console.error("app config does not feed Android and iOS from the version file");
  process.exit(1);
}
if (config.includes(version) || nativeHost.includes(version) || webHost.includes(version) || index.includes(version)) {
  console.error("version is copied outside the version file");
  process.exit(1);
}
if (!nativeHost.includes("accessabilityWidgetUrl") || !index.includes("accessability-host")) {
  console.error("native host does not use the shared url");
  process.exit(1);
}
if (!webHost.includes("wrapWithAccessAbility")) {
  console.error("web host missing");
  process.exit(1);
}
const integrity = read("medcall/client/accessability-widget.integrity").trim();
if (!/^sha384-[A-Za-z0-9+/]{64}$/.test(integrity)) {
  console.error("integrity file", integrity);
  process.exit(1);
}
// The widget tag must carry the hash from the integrity file, right after the pinned URL.
const sriTag = `${pin}" integrity="${integrity}" crossorigin="anonymous"></script>`;
for (const [name, text] of [["web", html], ["admin", adminHtml]]) {
  if (text.split(sriTag).length !== 2) {
    console.error(`${name} index.html does not load the widget with the hash from the integrity file`);
    process.exit(1);
  }
  const otherHash = text.replace(integrity, "sha384-" + "A".repeat(64));
  if (otherHash.split(sriTag).length === 2) {
    console.error(`${name} negative control failed`);
    process.exit(1);
  }
}
if (!config.includes("accessability-widget.integrity") || !config.includes("accessabilityWidgetIntegrity")) {
  console.error("app config does not feed Android and iOS from the integrity file");
  process.exit(1);
}
if (config.includes(integrity) || nativeHost.includes(integrity) || index.includes(integrity)) {
  console.error("hash is copied outside the integrity file");
  process.exit(1);
}
if (!nativeHost.includes('integrity="${integrity}" crossorigin="anonymous"') || !nativeHost.includes("SRI.test(integrity)")) {
  console.error("native host does not check the hash");
  process.exit(1);
}
console.log("widget platforms verification passed");
