package codes.sharky.steamwidget.model;

import java.time.LocalDate;

/**
 * Minutes a profile was online (any persona state other than offline) on one day.
 */
public record OnlineStatusDay(LocalDate date, int onlineMinutes) {
}
