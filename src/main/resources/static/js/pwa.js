/* Registers the service worker that makes steam-widget installable and offline-tolerant. */
(function () {
    if (!('serviceWorker' in navigator)) {
        return;
    }
    window.addEventListener('load', function () {
        navigator.serviceWorker.register('/sw.js', { scope: '/' }).catch(function (err) {
            console.warn('Service worker registration failed', err);
        });
    });
})();
