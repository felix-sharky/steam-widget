// Account page: linked Steam account, play tracking switch, signed-in devices and deletion.
// Everything goes through /api/account/*; changes that delete data ask for confirmation first.

document.addEventListener('DOMContentLoaded', async () => {
    const { fetchMe, confirmDialog, toggleTracking, toggleOnlineTracking, escapeHtml } = window.SteamWidgetAccount;
    const $ = (id) => document.getElementById(id);

    const showNotice = (text) => {
        $('accountNotice').textContent = text;
        $('accountNotice').hidden = false;
    };

    const LINK_NOTICES = {
        linked: 'Your Steam account is linked.',
        conflict: 'That Steam account belongs to another steam-widget account. Sign in there and unlink it first.',
        failed: "Linking didn't finish. Please try again."
    };
    const linkStatus = new URLSearchParams(window.location.search).get('link');
    if (LINK_NOTICES[linkStatus]) showNotice(LINK_NOTICES[linkStatus]);

    const me = await fetchMe();
    if (!me) {
        $('signedOutCard').hidden = false;
        return;
    }
    $('accountContent').hidden = false;

    // Steam account
    if (me.steamId) {
        $('steamLinked').hidden = false;
        $('steamProfileLink').textContent = me.displayName || me.steamId;
        $('steamProfileLink').href = `/u/${me.steamId}`;
        // Unlinking is only possible when another way to sign in exists.
        $('unlinkSteamBtn').hidden = (me.identities || []).length < 2;
    } else {
        $('steamNotLinked').hidden = false;
    }

    $('unlinkSteamBtn').addEventListener('click', async () => {
        const ok = await confirmDialog({
            title: 'Unlink your Steam account?',
            message: "You won't be able to sign in with Steam anymore. Your profile page and tracking stay as they are.",
            confirmLabel: 'Unlink',
            destructive: true
        });
        if (!ok) return;
        const response = await fetch('/api/account/identities/steam?confirmed=true', { method: 'DELETE', credentials: 'same-origin' });
        if (response.ok) window.location.reload();
        else showNotice("Couldn't unlink your Steam account.");
    });

    // Play tracking
    const renderTracking = (enabled) => {
        $('trackingCard').hidden = false;
        $('trackingText').textContent = enabled
            ? 'On. Your playtime is recorded every hour for your stats and Wrapped.'
            : 'Off. Turn it on to unlock streaks, trends, top games and Wrapped.';
        $('trackingToggle').textContent = enabled ? 'Turn off' : 'Turn on';
        $('trackingToggle').setAttribute('aria-checked', String(enabled));
        $('trackingToggle').dataset.enabled = String(enabled);
    };
    if (me.steamId) renderTracking(Boolean(me.tracking));

    // Online status tracking (needs play tracking)
    let playTrackingOn = Boolean(me.tracking);
    let onlineOn = false;
    const renderOnline = () => {
        $('onlineCard').hidden = false;
        const toggle = $('onlineToggle');
        toggle.disabled = !playTrackingOn;
        $('onlineText').textContent = !playTrackingOn
            ? 'Turn on play tracking first to record when you are online.'
            : onlineOn
                ? 'On. Your Steam online status is checked every few minutes for your stats.'
                : 'Off. Turn it on to see how long you are online each day and when you were last online.';
        toggle.textContent = onlineOn ? 'Turn off' : 'Turn on';
        toggle.setAttribute('aria-checked', String(onlineOn));
        toggle.dataset.enabled = String(onlineOn);
    };
    if (me.steamId) {
        fetch('/api/account/tracking/online', { credentials: 'same-origin' })
            .then(r => r.ok ? r.json() : null)
            .then(view => { if (view) { onlineOn = view.enabled; renderOnline(); } })
            .catch(() => {});
    }
    $('onlineToggle').addEventListener('click', async () => {
        try {
            const result = await toggleOnlineTracking($('onlineToggle').dataset.enabled !== 'true');
            if (result !== null) { onlineOn = result; renderOnline(); }
        } catch (e) {
            showNotice("Couldn't change online status tracking. Please try again.");
        }
    });

    $('trackingToggle').addEventListener('click', async () => {
        const next = $('trackingToggle').dataset.enabled !== 'true';
        try {
            const result = await toggleTracking(next);
            if (result !== null) {
                renderTracking(result);
                playTrackingOn = result;
                if (!result) onlineOn = false;
                renderOnline();
            }
        } catch (e) {
            showNotice("Couldn't change play tracking. Please try again.");
        }
    });

    // Signed-in devices
    const formatDate = (iso) => iso ? new Date(iso).toLocaleDateString(undefined, { dateStyle: 'medium' }) : '';
    const loadSessions = async () => {
        const response = await fetch('/api/account/sessions', { credentials: 'same-origin' });
        if (!response.ok) return;
        const sessions = await response.json();
        $('sessionList').innerHTML = sessions.map((s) => `
            <li class="flex items-center justify-between gap-4 py-3">
                <div class="flex items-center gap-3 min-w-0">
                    <span class="material-symbols-outlined text-on-surface-variant">${s.kind === 'APP' ? 'smartphone' : 'computer'}</span>
                    <div class="min-w-0">
                        <p class="text-on-surface font-semibold truncate">${escapeHtml(s.label || (s.kind === 'APP' ? 'Steam Widget app' : 'Web browser'))}${s.current ? ' <span class="text-primary text-xs font-bold uppercase ml-1">This device</span>' : ''}</p>
                        <p class="text-on-surface-variant text-xs">Last active ${escapeHtml(formatDate(s.lastUsedAt))}</p>
                    </div>
                </div>
                ${s.current ? '' : `<button type="button" data-session="${s.id}" class="text-on-surface-variant hover:text-primary text-sm font-semibold whitespace-nowrap">Sign out</button>`}
            </li>`).join('') || '<li class="py-3 text-on-surface-variant">Only this browser.</li>';
    };
    $('sessionList').addEventListener('click', async (event) => {
        const id = event.target.closest('button[data-session]')?.dataset.session;
        if (!id) return;
        const response = await fetch(`/api/account/sessions/${encodeURIComponent(id)}`, { method: 'DELETE', credentials: 'same-origin' });
        if (response.ok) loadSessions();
    });
    loadSessions();

    // Delete
    $('deleteAccountBtn').addEventListener('click', async () => {
        const ok = await confirmDialog({
            title: 'Delete your account?',
            message: "This signs you out everywhere, turns off play tracking and deletes your tracking data. This can't be undone.",
            confirmLabel: 'Delete account',
            destructive: true
        });
        if (!ok) return;
        const response = await fetch('/api/account?confirmed=true', { method: 'DELETE', credentials: 'same-origin' });
        if (response.ok) window.location.assign('/');
        else showNotice("Couldn't delete your account. Please try again.");
    });
});
