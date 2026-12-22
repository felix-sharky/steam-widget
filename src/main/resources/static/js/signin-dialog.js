// The sign-in dialog: one native <dialog> listing every sign-in method the server reports
// (GET /api/auth/providers). Loaded on demand by layout-effects.js when someone clicks a
// [data-signin] prompt; it never runs unless asked to.
//
//   SteamWidgetSignIn.open(openerElement, { next, returnTo, requiresSteam })
//     -> Promise<boolean>   true: the dialog is open; false: nothing to show (the caller falls
//                           back to the prompt's own link). Rejects if the provider list can't load.
(function () {
    const DISCORD_MARK = '<svg viewBox="0 0 24 24" class="w-5 h-5 shrink-0" fill="currentColor" aria-hidden="true"><path d="M20.317 4.3698a19.7913 19.7913 0 00-4.8851-1.5152.0741.0741 0 00-.0785.0371c-.211.3753-.4447.8648-.6083 1.2495-1.8447-.2762-3.68-.2762-5.4868 0-.1636-.3933-.4058-.8742-.6177-1.2495a.077.077 0 00-.0785-.037 19.7363 19.7363 0 00-4.8852 1.515.0699.0699 0 00-.0321.0277C.5334 9.0458-.319 13.5799.0992 18.0578a.0824.0824 0 00.0312.0561c2.0528 1.5076 4.0413 2.4228 5.9929 3.0294a.0777.0777 0 00.0842-.0276c.4616-.6304.8731-1.2952 1.226-1.9942a.076.076 0 00-.0416-.1057c-.6528-.2476-1.2743-.5495-1.8722-.8923a.077.077 0 01-.0076-.1277c.1258-.0943.2517-.1923.3718-.2914a.0743.0743 0 01.0776-.0105c3.9278 1.7933 8.18 1.7933 12.0614 0a.0739.0739 0 01.0785.0095c.1202.099.246.1981.3728.2924a.077.077 0 01-.0066.1276 12.2986 12.2986 0 01-1.873.8914.0766.0766 0 00-.0407.1067c.3604.698.7719 1.3628 1.225 1.9932a.076.076 0 00.0842.0286c1.961-.6067 3.9495-1.5219 6.0023-3.0294a.077.077 0 00.0313-.0552c.5004-5.177-.8382-9.6739-3.5485-13.6604a.061.061 0 00-.0312-.0286zM8.02 15.3312c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9555-2.4189 2.157-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.9555 2.4189-2.1569 2.4189zm7.9748 0c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9554-2.4189 2.1569-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.946 2.4189-2.1568 2.4189Z"/></svg>';

    const escapeHtml = (text) => String(text).replace(/[&<>"']/g, (c) => (
        { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

    let dialog = null;
    let lastOpener = null;

    const fetchProviders = async () => {
        const response = await fetch('/api/auth/providers', { credentials: 'same-origin' });
        if (!response.ok) throw new Error('providers unavailable');
        const body = await response.json();
        if (!body || !Array.isArray(body.providers)) throw new Error('providers malformed');
        return body.providers;
    };

    // Carry the prompt's own destination (claim page, return page) over to whichever provider is picked.
    const loginHref = (provider, options) => {
        const query = new URLSearchParams();
        if (options.returnTo) query.set('returnTo', options.returnTo);
        if (options.next) query.set('next', options.next);
        const text = query.toString();
        return provider.loginPath + (text ? `?${text}` : '');
    };

    const rowClasses = 'flex flex-col items-center justify-center gap-1 min-h-14 text-on-surface px-4 py-2 rounded-lg border border-outline-variant/60 bg-surface-container '
        + 'hover:bg-surface-container-highest focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary '
        + 'transition-colors active:scale-[0.99]';

    const rowMarkup = (provider, options) => {
        const href = escapeHtml(loginHref(provider, options));
        const hint = provider.hint
            ? `<span class="text-on-surface-variant text-xs text-center">${escapeHtml(provider.hint)}</span>` : '';
        const label = escapeHtml(provider.label);
        let tile;
        if (provider.id === 'steam') {
            tile = '<img src="/img/steam-icon.svg" alt="" class="w-8 h-8 shrink-0">';
        } else if (provider.id === 'discord') {
            tile = `<span class="inline-flex items-center justify-center w-8 h-8 rounded-md text-white" style="background:#5865F2">${DISCORD_MARK}</span>`;
        } else {
            tile = `<span class="inline-flex items-center justify-center w-8 h-8 rounded-md bg-surface-container-highest text-on-surface font-semibold">${escapeHtml(provider.label.charAt(0))}</span>`;
        }
        const body = `<span class="inline-flex items-center gap-3 font-semibold">${tile}Continue with ${label}</span>`;
        return `<a href="${href}" class="${rowClasses}" data-umami-event="signin_${escapeHtml(provider.id)}">${body}${hint}</a>`;
    };

    const build = () => {
        const element = document.createElement('dialog');
        element.id = 'signinDialog';
        element.setAttribute('aria-labelledby', 'signinTitle');
        element.className = 'p-0 m-auto w-[min(92vw,26rem)] bg-transparent text-on-surface backdrop:bg-black/60';
        element.innerHTML = `
            <div class="rounded-xl bg-surface-container-high border border-outline-variant/20 shadow-lg p-6">
                <div class="flex items-start justify-between gap-4">
                    <div>
                        <h2 id="signinTitle" class="font-headline-sm text-headline-sm text-on-surface">Sign in</h2>
                        <p class="text-on-surface-variant font-body-md mt-1">Choose how you want to sign in.</p>
                    </div>
                    <button type="button" data-signin-close aria-label="Close" class="p-1 -mt-1 -mr-1 rounded-lg text-on-surface-variant hover:text-primary transition-colors">
                        <span class="material-symbols-outlined">close</span>
                    </button>
                </div>
                <div data-signin-list class="flex flex-col gap-3 mt-5"></div>
            </div>`;
        element.addEventListener('click', (event) => {
            // A click on the backdrop lands on the <dialog> itself; its content fills the rest.
            if (event.target === element || event.target.closest('[data-signin-close]')) element.close();
        });
        element.addEventListener('close', () => {
            if (lastOpener && document.contains(lastOpener)) lastOpener.focus();
        });
        document.body.appendChild(element);
        return element;
    };

    const open = async (opener, options = {}) => {
        if (dialog && dialog.open) return true;
        let providers = await fetchProviders();
        if (options.requiresSteam) providers = providers.filter((provider) => provider.providesSteamId);
        if (!providers.length) return false;

        dialog = dialog || build();
        lastOpener = opener || null;
        dialog.querySelector('[data-signin-list]').innerHTML = providers.map((provider) => rowMarkup(provider, options)).join('');
        dialog.showModal();
        const first = dialog.querySelector('[data-signin-list] a');
        if (first) first.focus();
        return true;
    };

    window.SteamWidgetSignIn = { open };
})();
