package codes.sharky.steamwidget.model;

/**
 * One way to sign in, as the front end needs it for the sign-in dialog and the account page.
 * {@code id} is the lower-case {@code AccountIdentity.Provider} name; {@code providesSteamId} is false
 * for providers that cannot say which Steam account a person has, so prompts that need one skip them.
 */
public record AuthProviderInfo(String id, String label, String loginPath, String linkPath,
                               boolean providesSteamId, String hint) {
}
