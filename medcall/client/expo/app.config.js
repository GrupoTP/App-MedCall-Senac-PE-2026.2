// Expo configuration, read when Metro starts, when the PWA is exported and when `expo prebuild`
// generates android/ and ios/. It replaces app.json, which cannot hold comments.
//
// The app reads this object at runtime through expo-constants (Constants.expoConfig), so `extra`
// is how the build passes values to the Kotlin code.
const fs = require("fs");
const path = require("path");

const accessabilityWidgetVersion = fs
  .readFileSync(path.join(__dirname, "../accessability-widget.version"), "utf8")
  .trim();
const accessabilityWidgetUrl =
  "https://cdn.jsdelivr.net/npm/@thaynabds/accessability-widget@" +
  accessabilityWidgetVersion +
  "/src/accessability-widget.js";
// SRI hash of that file. If the CDN ever serves different bytes, the WebView refuses to run them.
const accessabilityWidgetIntegrity = fs
  .readFileSync(path.join(__dirname, "../accessability-widget.integrity"), "utf8")
  .trim();
if (!/^sha384-[A-Za-z0-9+/]{64}$/.test(accessabilityWidgetIntegrity)) {
  throw new Error("accessability-widget.integrity must hold one sha384 SRI hash");
}

module.exports = () => ({
  name: "MedCall",
  // Project id for Expo's tools. Changing it does not rename the app.
  slug: "medcall",
  version: "1.0.0",
  orientation: "portrait",
  icon: "./assets/icon.png",
  // The interface has a single, light theme. On the web the accessibility bar offers a dark mode.
  userInterfaceStyle: "light",

  ios: {
    bundleIdentifier: "grupotp.medcall",
    supportsTablet: true,
  },

  android: {
    // Application id on the device. Changing it installs a separate app instead of an update.
    package: "grupotp.medcall",
    // Launcher icon on Android 8+: the mark over white, from medcall-icon-android-foreground.svg.
    adaptiveIcon: {
      backgroundColor: "#ffffff",
      foregroundImage: "./assets/adaptive-icon.png",
    },
  },

  // public/ is copied as is next to the bundle: index.html, manifest.json, sw.js and the icons.
  // The browser reads public/manifest.json, so a change to the values below goes there too.
  web: {
    bundler: "metro",
    // A single index.html for every address; the Kotlin app does the navigation.
    output: "single",
    favicon: "./assets/favicon.png",
    // Fills %WEB_TITLE% in public/index.html.
    name: "MedCall",
    shortName: "MedCall",
    themeColor: "#2d7dd2",
    backgroundColor: "#eef4fa",
    display: "standalone",
  },

  plugins: [
    // Local database of the signed-in account on Android. The PWA keeps it in the service worker.
    "expo-sqlite",
    // Nunito and Poppins, loaded by the Kotlin app.
    "expo-font",
    [
      "expo-build-properties",
      {
        android: {
          // Allows plain HTTP. The release build calls http://localhost:8080, which `adb reverse`
          // sends to the server on the computer. Development only: in production the API uses
          // HTTPS and this goes away.
          usesCleartextTraffic: true,
        },
      },
    ],
    // Fixes for the generated android/ folder; each one is explained in the plugin.
    "./plugins/withKotlinAndroidBuild",
  ],

  extra: {
    // API_BASE_URL: address of the server, such as https://api.example.com. Unset in development,
    // where the app calls port 8080 on the computer that serves the bundle. Empty, not null: Expo
    // serializes the config and turns null into {}, which the Kotlin side cannot read as a string.
    apiBaseUrl: process.env.API_BASE_URL || "",
    accessabilityWidgetVersion,
    accessabilityWidgetUrl,
    accessabilityWidgetIntegrity,
  },
});
