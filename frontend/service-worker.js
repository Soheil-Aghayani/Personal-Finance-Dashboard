"use strict";

const CACHE_NAME = "money-saver-shell-v12";
const APP_SHELL = [
  "./",
  "./index.html",
  "./manifest.webmanifest",
  "./Estedad-variable.ttf",
  "./currency-symbol.svg",
  "./assets/icons/calendar-date-linear.svg",
  "./assets/icons/check-linear.svg",
  "./assets/icons/close-linear.svg",
  "./assets/icons/bank-linear.svg",
  "./assets/icons/wallet-money-linear.svg",
  "./assets/logos/bank-ayandeh.svg",
  "./assets/logos/bank-blubank.svg",
  "./assets/logos/bank-eghtesad-novin.svg",
  "./assets/logos/bank-melli.svg",
  "./assets/logos/bank-parsian.svg",
  "./assets/logos/bank-resalat.svg",
  "./assets/logos/digikala.svg",
  "./assets/logos/snap-pay.svg",
  "./assets/logos/torob-pay.svg",
  "./assets/pwa/icon-192.png",
  "./assets/pwa/icon-512.png"
];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(CACHE_NAME).then((cache) => cache.addAll(APP_SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(caches.keys().then((keys) => Promise.all(keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key)))).then(() => self.clients.claim()));
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin) return;

  if (request.mode === "navigate") {
    event.respondWith(fetch(request).then((response) => {
      const copy = response.clone();
      caches.open(CACHE_NAME).then((cache) => cache.put(request, copy));
      return response;
    }).catch(async () => (await caches.match(request)) || caches.match("./index.html")));
    return;
  }

  event.respondWith(caches.match(request).then((cached) => {
    const refreshed = fetch(request).then((response) => {
      if (response.ok) caches.open(CACHE_NAME).then((cache) => cache.put(request, response.clone()));
      return response;
    }).catch(() => null);
    return cached || refreshed;
  }));
});
