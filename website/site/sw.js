const PREFIX = "metromax-site-";
const CACHE = PREFIX + "f606f982b0eb630bc3d5";
const ASSET_VERSION = "20261221-1";
const FILES = new Set([
  "/404.html",
  "/assets/css/city.css",
  "/assets/css/guides.css",
  "/assets/css/languages.css",
  "/assets/css/presentation.css",
  "/assets/css/style.css",
  "/assets/data/isfahan.json",
  "/assets/data/mashhad.json",
  "/assets/data/shiraz.json",
  "/assets/data/tabriz.json",
  "/assets/data/tehran.json",
  "/assets/fonts/vazirmatn_black.woff2",
  "/assets/fonts/vazirmatn_bold.woff2",
  "/assets/fonts/vazirmatn_regular.woff2",
  "/assets/img/apple-touch-icon.png",
  "/assets/img/favicon.svg",
  "/assets/img/icon-192.png",
  "/assets/img/icon-512.png",
  "/assets/img/isfahan_siosepol.png",
  "/assets/img/map-isfahan.svg",
  "/assets/img/map-karaj.svg",
  "/assets/img/map-mashhad.svg",
  "/assets/img/map-shiraz.svg",
  "/assets/img/map-tabriz.svg",
  "/assets/img/map-tehran-karaj.svg",
  "/assets/img/map-tehran.svg",
  "/assets/img/mashhad_shrine.png",
  "/assets/img/maskable-512.png",
  "/assets/img/network-en.svg",
  "/assets/img/network.svg",
  "/assets/img/shiraz_hafezieh.png",
  "/assets/img/tabriz_kabud.png",
  "/assets/img/tehran_azadi.png",
  "/assets/js/app.js",
  "/assets/js/cities.js",
  "/assets/js/download.js",
  "/assets/js/main.js",
  "/assets/js/map-isfahan.js",
  "/assets/js/map-karaj.js",
  "/assets/js/map-mashhad.js",
  "/assets/js/map-shiraz.js",
  "/assets/js/map-tabriz.js",
  "/assets/js/map-tehran.js",
  "/assets/js/mapdata.js",
  "/assets/js/mapdraw.js",
  "/assets/js/offline.js",
  "/assets/js/preview.js",
  "/assets/js/route.js",
  "/cities.html",
  "/en/404.html",
  "/en/cities.html",
  "/en/index.html",
  "/en/isfahan.html",
  "/en/karaj.html",
  "/en/mashhad.html",
  "/en/shiraz.html",
  "/en/tabriz.html",
  "/en/tehran.html",
  "/index.html",
  "/isfahan.html",
  "/karaj.html",
  "/manifest.webmanifest",
  "/mashhad.html",
  "/shiraz.html",
  "/tabriz.html",
  "/tehran.html"
]);

// Keep the previous worker active until the complete new bundle is available.
self.addEventListener("install", event => {
  event.waitUntil(caches.open(CACHE).then(cache => Promise.all(Array.from(FILES, async path => {
    const response = await fetch(path + "?v=" + ASSET_VERSION, {cache: "reload", redirect: "error"});
    if (!response.ok || response.redirected) throw new Error(path);
    await cache.put(path, response);
  }))).then(() => self.skipWaiting()));
});
self.addEventListener("activate", event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys
    .filter(key => key.startsWith(PREFIX) && key !== CACHE)
    .map(key => caches.delete(key)))).then(() => self.clients.claim()));
});
self.addEventListener("fetch", event => {
  const url = new URL(event.request.url);
  const path = url.pathname === "/" ? "/index.html" : url.pathname;
  if (event.request.method !== "GET" || url.origin !== self.location.origin || !FILES.has(path)) return;
  event.respondWith((async () => {
    const cache = await caches.open(CACHE);
    if (event.request.mode === "navigate") {
      try {
        const response = await fetch(event.request);
        if (!response.ok || response.redirected) return response;
        await cache.put(path, response.clone()).catch(() => {});
        return response;
      } catch {
        return await cache.match(path) || Response.error();
      }
    }
    if (url.searchParams.get("v") === ASSET_VERSION) {
      try {
        const response = await fetch(event.request);
        if (!response.ok || response.redirected) return await cache.match(path) || response;
        await cache.put(path, response.clone()).catch(() => {});
        return response;
      } catch {
        return await cache.match(path) || Response.error();
      }
    }
    return await cache.match(path) || fetch(event.request);
  })());
});
