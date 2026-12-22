// Explains a failed Discord sign-in: the server redirects to /?login=<reason>.
(function () {
    const LOGIN_NOTICES = {
        discord_no_steam: 'Link your Steam account in Discord first (User Settings, Connections), then try again.',
        failed: "Sign-in didn't finish. Please try again."
    };

    document.addEventListener('DOMContentLoaded', () => {
        const reason = new URLSearchParams(window.location.search).get('login');
        const notice = document.getElementById('loginNotice');
        if (notice && LOGIN_NOTICES[reason]) {
            notice.textContent = LOGIN_NOTICES[reason];
            notice.hidden = false;
        }
    });
})();
