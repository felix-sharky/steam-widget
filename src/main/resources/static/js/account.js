// Account page: linked Steam account, who can see the page and stats, page sections, tracking switches,
// signed-in devices and deletion.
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
    // Other providers report link=<id>_<status>; the notice names the provider from the server's list.
    const providersPromise = fetch('/api/auth/providers', { credentials: 'same-origin' })
        .then((response) => (response.ok ? response.json() : { providers: [] }))
        .then((body) => (Array.isArray(body.providers) ? body.providers : []))
        .catch(() => []);
    const linkStatus = new URLSearchParams(window.location.search).get('link');
    if (LINK_NOTICES[linkStatus]) {
        showNotice(LINK_NOTICES[linkStatus]);
    } else if (linkStatus && linkStatus.includes('_')) {
        const [providerId, status] = [linkStatus.slice(0, linkStatus.indexOf('_')), linkStatus.slice(linkStatus.indexOf('_') + 1)];
        const provider = (await providersPromise).find((candidate) => candidate.id === providerId);
        if (provider) {
            showNotice({
                linked: `Your ${provider.label} account is connected.`,
                conflict: `That ${provider.label} account belongs to another steam-widget account. Sign in there and disconnect it first.`,
                failed: `Connecting ${provider.label} didn't finish. Please try again.`
            }[status] || "Connecting didn't finish. Please try again.");
        }
    }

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

    // Other sign-in methods: every configured provider except Steam, from the server's list
    const providers = (await providersPromise).filter((provider) => provider.id !== 'steam');
    if (providers.length) {
        const connected = new Set((me.identities || []).map((identity) => String(identity.provider).toLowerCase()));
        const onlyIdentity = (me.identities || []).length < 2;
        const rowClass = 'flex flex-wrap items-center justify-between gap-4';
        $('otherMethodsList').innerHTML = providers.map((provider) => {
            const label = escapeHtml(provider.label);
            const id = escapeHtml(provider.id);
            if (connected.has(provider.id)) {
                return `<div class="${rowClass}">
                    <p class="text-on-surface font-body-md"><span class="font-semibold">${label}</span> is connected. You can sign in with it.</p>
                    ${onlyIdentity ? '' : `<button type="button" data-disconnect="${id}" class="text-on-surface-variant hover:text-primary text-sm font-semibold">Disconnect ${label}</button>`}
                </div>`;
            }
            return `<div class="${rowClass}">
                <p class="text-on-surface-variant font-body-md">Connect <span class="font-semibold">${label}</span> to sign in with it.</p>
                <a href="${escapeHtml(provider.linkPath)}" data-umami-event="link_${id}_account" class="badge-btn-primary inline-flex items-center gap-1.5 px-4 py-2 rounded-lg font-bold text-sm transition-all duration-150 active:scale-95">Connect ${label}</a>
            </div>`;
        }).join('');
        $('otherMethodsCard').classList.remove('hidden');
        $('otherMethodsList').querySelectorAll('[data-disconnect]').forEach((button) => {
            const provider = providers.find((candidate) => candidate.id === button.dataset.disconnect);
            button.addEventListener('click', async () => {
                const ok = await confirmDialog({
                    title: `Disconnect ${provider.label}?`,
                    message: `You won't be able to sign in with ${provider.label} anymore. Your profile page and tracking stay as they are.`,
                    confirmLabel: 'Disconnect',
                    destructive: true
                });
                if (!ok) return;
                const response = await fetch(`/api/account/identities/${encodeURIComponent(provider.id)}?confirmed=true`, { method: 'DELETE', credentials: 'same-origin' });
                if (response.ok) window.location.reload();
                else showNotice(`Couldn't disconnect ${provider.label}.`);
            });
        });
    }

    // Page audience, claim and sections
    const sectionBoxes = document.querySelectorAll('input[data-section]');
    const audienceRadios = document.querySelectorAll('input[name="audience"]');
    const renderPage = (view) => {
        $('pageCard').hidden = false;
        $('pageLink').href = `/u/${view.steamId}`;
        audienceRadios.forEach((radio) => { radio.checked = radio.value === view.audience; });
        $('claimText').textContent = view.claimed
            ? 'Your page is claimed: search engines can index it (when public) and you choose which sections it shows.'
            : 'Claim your page to let search engines index it (when public) and to choose which sections it shows.';
        $('claimToggle').textContent = view.claimed ? 'Un-claim page' : 'Claim page';
        $('claimToggle').dataset.claimed = String(view.claimed);
        $('sectionToggles').hidden = !view.claimed;
        sectionBoxes.forEach((box) => { box.checked = Boolean(view[box.dataset.section]); });
    };
    const savePage = async (changes) => {
        try {
            const response = await fetch('/api/account/profile-page', {
                method: 'PUT',
                credentials: 'same-origin',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(changes)
            });
            if (!response.ok) throw new Error(`${response.status}`);
            renderPage(await response.json());
        } catch (e) {
            showNotice("Couldn't save your page settings. Please try again.");
            loadPage();
        }
    };
    const loadPage = async () => {
        const response = await fetch('/api/account/profile-page', { credentials: 'same-origin' });
        if (response.ok) renderPage(await response.json());
    };
    if (me.steamId) loadPage();
    audienceRadios.forEach((radio) => radio.addEventListener('change', () => savePage({ audience: radio.value })));
    sectionBoxes.forEach((box) => box.addEventListener('change', () => savePage({ [box.dataset.section]: box.checked })));
    $('claimToggle').addEventListener('click', async () => {
        const claimed = $('claimToggle').dataset.claimed === 'true';
        if (claimed && !await confirmDialog({
            title: 'Un-claim your page?',
            message: 'Your page goes back to the default: not indexed and all sections shown. Nothing is deleted and you can claim it again any time.',
            confirmLabel: 'Un-claim',
            destructive: true
        })) return;
        savePage({ claimed: !claimed });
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

    $('logoutAllBtn').addEventListener('click', async () => {
        const ok = await confirmDialog({
            title: 'Sign out on every device?',
            message: "You'll be signed out here and on all your other browsers and apps. You can sign in again any time.",
            confirmLabel: 'Sign out everywhere',
            destructive: true
        });
        if (!ok) return;
        const response = await fetch('/api/account/logout-all', { method: 'POST', credentials: 'same-origin' });
        if (response.ok) window.location.assign('/');
        else showNotice("Couldn't sign you out everywhere. Please try again.");
    });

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
