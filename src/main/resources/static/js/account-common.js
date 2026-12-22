// Shared account helpers: who is signed in, the confirmation dialog, and the play tracking
// toggle. Signed in with a linked Steam account, the "enable/disable tracking" links on the
// Playing Stats and Wrapped pages flip tracking directly after a confirmation, instead of
// going through a Steam login round trip. Signed out (or looking at someone else's profile),
// the links keep working the old way.

(() => {
    const json = { 'Content-Type': 'application/json' };

    const fetchMe = async () => {
        try {
            const response = await fetch('/api/account/me', { credentials: 'same-origin' });
            return response.ok ? await response.json() : null;
        } catch (e) {
            return null;
        }
    };

    const escapeHtml = (text) => String(text ?? '').replace(/[&<>"']/g, (c) => ({
        '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[c]));

    /** Shows a modal confirmation; resolves true when the person confirms. */
    const confirmDialog = ({ title, message, confirmLabel, destructive = false }) => new Promise((resolve) => {
        const dialog = document.createElement('dialog');
        dialog.className = 'glass-card rounded-xl p-0 max-w-md w-[calc(100%-2rem)] text-on-surface backdrop:bg-black/60';
        dialog.innerHTML = `
            <form method="dialog" class="p-stack-lg space-y-4">
                <h2 class="font-headline-sm text-headline-sm text-on-surface">${escapeHtml(title)}</h2>
                <p class="text-on-surface-variant font-body-md">${escapeHtml(message)}</p>
                <div class="flex justify-end gap-3 pt-2">
                    <button value="cancel" class="px-5 py-2 rounded-lg font-semibold text-on-surface-variant hover:text-primary transition-colors">Cancel</button>
                    <button value="confirm" class="${destructive
                        ? 'px-5 py-2 rounded-lg font-bold bg-error text-white hover:opacity-90'
                        : 'badge-btn-primary px-5 py-2 rounded-lg font-bold'} transition-all duration-150 active:scale-95">${escapeHtml(confirmLabel)}</button>
                </div>
            </form>`;
        dialog.addEventListener('close', () => {
            resolve(dialog.returnValue === 'confirm');
            dialog.remove();
        });
        document.body.appendChild(dialog);
        dialog.showModal();
    });

    const TRACKING_COPY = {
        true: {
            title: 'Start recording your playtime?',
            message: 'Steam Widget checks your recently played games every hour and keeps the history for your stats and Wrapped. You can turn it off any time.',
            confirmLabel: 'Turn on tracking',
            destructive: false
        },
        false: {
            title: 'Stop play tracking?',
            message: "Recording stops now and your recorded play sessions are deleted. This can't be undone.",
            confirmLabel: 'Turn off and delete',
            destructive: true
        }
    };

    /** Asks for confirmation, then turns tracking on or off. Resolves the new state, or null. */
    const toggleTracking = async (enabled) => {
        if (!await confirmDialog(TRACKING_COPY[enabled])) return null;
        const response = await fetch('/api/account/tracking', {
            method: 'PUT',
            credentials: 'same-origin',
            headers: json,
            body: JSON.stringify({ enabled, confirmed: true })
        });
        if (!response.ok) throw new Error(`Tracking change failed: ${response.status}`);
        return (await response.json()).enabled;
    };

    const ONLINE_COPY = {
        true: {
            title: 'Record your online status?',
            message: 'Steam Widget checks every few minutes whether you are online on Steam and keeps that history for your stats. You can turn it off any time.',
            confirmLabel: 'Turn on online status',
            destructive: false
        },
        false: {
            title: 'Stop online status tracking?',
            message: "Recording stops now and your recorded online status history is deleted. This can't be undone.",
            confirmLabel: 'Turn off and delete',
            destructive: true
        }
    };

    /** Asks for confirmation, then turns online status tracking on or off. Resolves the new state, or null. */
    const toggleOnlineTracking = async (enabled) => {
        if (!await confirmDialog(ONLINE_COPY[enabled])) return null;
        const response = await fetch('/api/account/tracking/online', {
            method: 'PUT',
            credentials: 'same-origin',
            headers: json,
            body: JSON.stringify({ enabled, confirmed: true })
        });
        if (!response.ok) throw new Error(`Online tracking change failed: ${response.status}`);
        return (await response.json()).enabled;
    };

    /**
     * Shows a notice at the top of the page when a stats request was refused because the profile
     * is friends-only or private. Resolves true when the response was such a refusal.
     */
    const noticeIfRestricted = async (response) => {
        if (response.status !== 403) return false;
        let body = null;
        try { body = await response.clone().json(); } catch (e) { return false; }
        if (!body || body.error !== 'profile_not_public') return false;
        if (!document.getElementById('profileRestrictedNotice')) {
            const notice = document.createElement('div');
            notice.id = 'profileRestrictedNotice';
            notice.setAttribute('role', 'status');
            notice.className = 'glass-card p-stack-md rounded-xl text-on-surface mb-4';
            const friends = body.visibility === 'FRIENDS';
            const next = ['/playing-stats.html', '/wrapped.html'].includes(window.location.pathname) ? window.location.pathname : null;
            notice.innerHTML = friends
                ? `This profile is shared with Steam friends only.${body.reason === 'SIGN_IN_REQUIRED' && next
                    ? ` <a class="text-primary font-semibold hover:underline" href="/steam/login?next=${next}" data-signin data-signin-requires="steam">Sign in</a> to check.`
                    : ' If you are friends, the owner\'s or your own Steam friend list has to be public so it can be verified.'}`
                : 'This profile is private.';
            (document.querySelector('main') || document.body).prepend(notice);
        }
        return true;
    };

    const pageSteamId = () => document.getElementById('steamId')?.value?.trim()
        || new URLSearchParams(window.location.search).get('steamId')?.trim()
        || null;

    // Take over the old tracking links when the signed-in account owns the profile on the page.
    const interceptTrackingLinks = async () => {
        const links = document.querySelectorAll('a[href="/steam/tracking/enable"], a[href="/steam/tracking/disable"]');
        if (links.length === 0) return;
        const me = await fetchMe();
        if (!me?.steamId) return;

        links.forEach((link) => {
            link.addEventListener('click', async (event) => {
                const shown = pageSteamId();
                if (shown && shown !== me.steamId) return; // someone else's profile: old flow
                event.preventDefault();
                const enable = link.getAttribute('href').endsWith('/enable');
                try {
                    const result = await toggleTracking(enable);
                    if (result === null) return;
                    const url = new URL(window.location.href);
                    url.searchParams.set('steamId', me.steamId);
                    window.location.assign(url.toString());
                } catch (e) {
                    alert("Couldn't change play tracking. Please try again.");
                }
            });
        });
    };

    window.SteamWidgetAccount = { fetchMe, confirmDialog, toggleTracking, toggleOnlineTracking, noticeIfRestricted, escapeHtml };
    document.addEventListener('DOMContentLoaded', interceptTrackingLinks);
})();
