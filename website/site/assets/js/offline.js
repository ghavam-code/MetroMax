// Registration is optional. Routing also works in browsers without storage.
if ("serviceWorker" in navigator && window.isSecureContext) {
  var version = window.METROMAX_ASSET_VERSION || "";
  var script = version ? "/sw.js?v=" + version : "/sw.js";
  navigator.serviceWorker.register(script, {updateViaCache: "none"})
    .catch(() => console.warn("MetroMax offline registration failed"));
}
