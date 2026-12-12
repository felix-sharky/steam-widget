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

    private SessionAttributes() {
    }
}
