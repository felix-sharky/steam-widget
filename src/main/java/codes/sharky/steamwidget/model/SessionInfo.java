package codes.sharky.steamwidget.model;

/**
 * The current visitor's session state, for client-side scripts that can't read
 * {@code HttpSession} directly (static pages, not server-rendered). {@code accountId} is set once
 * the visitor is signed in to an account; {@code steamId} when that account has Steam linked.
 */
public record SessionInfo(String steamId, String accountId) {
}
