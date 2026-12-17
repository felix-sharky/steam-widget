package codes.sharky.steamwidget.model;

/**
 * Outcome of checking whether a visitor may see a profile's page and stats.
 */
public enum AccessDecision {
    ALLOWED,
    /** The profile is friends-only and the visitor isn't signed in with Steam. */
    SIGN_IN_REQUIRED,
    /** The profile is friends-only and the visitor isn't a (verifiable) friend. */
    NOT_A_FRIEND,
    /** The profile is private. */
    PRIVATE;

    public boolean allowed() {
        return this == ALLOWED;
    }
}
