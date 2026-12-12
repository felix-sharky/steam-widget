package codes.sharky.steamwidget.model;

/** Per-account notification opt-ins; every type is off until the user turns it on. */
public record PushPrefs(boolean streakAtRisk, boolean streakMilestone, boolean nowPlaying,
                        boolean wrappedReady, boolean weeklyRecap) {

    public static final PushPrefs ALL_OFF = new PushPrefs(false, false, false, false, false);
}
