/* steam-widget service worker.
 *
 * - Precaches an offline fallback page and the app icons.
 * - Static assets (css/js/img) are served stale-while-revalidate.
 * - Third-party CDN assets (Tailwind, fonts, icons) are cached after first use so pages still
 *   render offline.
 * - Page navigations always go to the network (pages can be personalised or private, so HTML is
 *   never cached); if the network is down the offline page is shown.
 * - API calls, widgets, auth flows and every non-GET request are never touched.
 *
 * Bump CACHE_VERSION to drop all old caches on the next activation.
 */
const CACHE_VERSION = 'v1';
const STATIC_CACHE = 'sw-static-' + CACHE_VERSION;
const CDN_CACHE = 'sw-cdn-' + CACHE_VERSION;
const OFFLINE_URL = '/offline.html';

const PRECACHE = [
    OFFLINE_URL,
    '/css/themes.css',
    '/css/badge-ui.css',
    '/js/tailwind-theme-badge.js',
    '/img/logo.png',
    '/img/logo-192.png',
    '/img/logo-512.png'
];

const CDN_HOSTS = [
    'cdn.tailwindcss.com',
    'cdn.jsdelivr.net',
    'fonts.bunny.net'
];

const STATIC_ASSET = /\.(?:css|js|png|svg|jpg|jpeg|gif|webp|ico|woff2?|ttf|otf|webmanifest|mp3)$/i;

self.addEventListener('install', event => {
    event.waitUntil(
        caches.open(STATIC_CACHE)
            .then(cache => cache.addAll(PRECACHE))
            .then(() => self.skipWaiting())
    );
});

self.addEventListener('activate', event => {
    event.waitUntil(
        caches.keys()
            .then(keys => Promise.all(
                keys.filter(key => key.startsWith('sw-') && key !== STATIC_CACHE && key !== CDN_CACHE)
                    .map(key => caches.delete(key))))
            .then(() => self.clients.claim())
    );
});

self.addEventListener('fetch', event => {
    const request = event.request;
    if (request.method !== 'GET') {
        return;
    }
    const url = new URL(request.url);

    if (request.mode === 'navigate') {
        if (url.origin === self.location.origin) {
            event.respondWith(fetch(request).catch(() => caches.match(OFFLINE_URL)));
        }
        return;
    }

    if (url.origin === self.location.origin) {
        // Never intercept the worker itself, or Range requests (audio/video seeking).
        if (url.pathname === '/sw.js' || request.headers.has('range')) {
            return;
        }
        if (STATIC_ASSET.test(url.pathname) && !url.pathname.startsWith('/api/')) {
            event.respondWith(staleWhileRevalidate(request, STATIC_CACHE));
        }
        return;
    }

    if (CDN_HOSTS.includes(url.hostname)) {
        event.respondWith(staleWhileRevalidate(request, CDN_CACHE));
    }
});

function staleWhileRevalidate(request, cacheName) {
    return caches.open(cacheName).then(cache =>
        cache.match(request).then(cached => {
            const network = fetch(request).then(response => {
                // Cache good same-origin responses and opaque/CORS CDN responses; skip errors.
                if (response && (response.ok || response.type === 'opaque')) {
                    cache.put(request, response.clone());
                }
                return response;
            });
            if (cached) {
                network.catch(() => {});
                return cached;
            }
            return network;
        })
    );
}
