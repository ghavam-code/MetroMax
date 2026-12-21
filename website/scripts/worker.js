const PREFIX = "metromax-site-";
const CACHE = PREFIX + "__VERSION__";
const ASSET_VERSION = "__ASSET_VERSION__";
const FILES = new Set(__FILES__);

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
