package codes.sharky.steamwidget.model;

/** One game shown in a profile page's top-games list. */
public record GameSummary(String name, String iconUrl, String fallbackIconUrl, String playtimeFormatted) {
}
