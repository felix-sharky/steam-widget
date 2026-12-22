package codes.sharky.steamwidget.service;

/** Shared HttpSession attribute names used across the claim/settings flow. */
public final class SessionAttributes {

    /** The Steam ID the current session authenticated as, via Steam OpenID login. */
    public static final String AUTHENTICATED_STEAM_ID = "authenticatedSteamId";

    /** Pending claim target stashed before redirecting to Steam, read back on callback. */
    public static final String CLAIM_RETURN_TO = "claimReturnTo";

    /** Pending native-app deep link (e.g. steamwidget://auth), stashed before the Steam redirect. */
    public static final String APP_LOGIN_REDIRECT = "appLoginRedirect";

    /** Request attribute set by the bearer filter with the Steam ID of a native-app caller. */
    public static final String BEARER_STEAM_ID = "bearerSteamId";

    /** The account the current web session is signed in to (stored as a UUID string). */
    public static final String ACCOUNT_ID = "accountId";

    /** Id of the remember-me token behind the current web session, to mark it in the sessions list. */
    public static final String WEB_TOKEN_ID = "webTokenId";

    /** Where to send the browser after a plain web login (allow-listed page path). */
    public static final String LOGIN_NEXT = "loginNext";

    /** Account that started the Steam linking flow, stashed before the Steam redirect. */
    public static final String LINK_ACCOUNT_ID = "linkAccountId";

    /** App deep link (e.g. steamwidget://linked) to return to after linking from the app. */
    public static final String LINK_APP_REDIRECT = "linkAppRedirect";

    /** Request attribute set by the bearer filter with the account of a native-app caller. */
    public static final String BEARER_ACCOUNT_ID = "bearerAccountId";

    /** Request attribute set by the bearer filter with the id of the caller's account token. */
    public static final String BEARER_TOKEN_ID = "bearerTokenId";

    /** Random state sent to Discord for a login, checked and cleared on the callback. */
    public static final String DISCORD_LOGIN_STATE = "discordLoginState";

    /** Random state sent to Discord for linking, checked and cleared on the callback. */
    public static final String DISCORD_LINK_STATE = "discordLinkState";

    private SessionAttributes() {
    }
}
