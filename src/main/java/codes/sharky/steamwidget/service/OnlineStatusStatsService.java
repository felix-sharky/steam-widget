package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.OnlineStatusTracker;
import codes.sharky.steamwidget.model.OnlineStatusDay;
import codes.sharky.steamwidget.repository.OnlineStatusTrackerRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Turns the recorded persona state changes into daily online minutes and a last-online time.
 */
@Service
public class OnlineStatusStatsService {

    private final OnlineStatusTrackerRepository repository;

    public OnlineStatusStatsService(OnlineStatusTrackerRepository repository) {
        this.repository = repository;
    }

    /**
     * Online minutes for every day from {@code from} to {@code to} inclusive (days without data are 0).
     * A state lasts until the next recorded change, the last one until now; spans crossing midnight are split.
     */
    public List<OnlineStatusDay> dailyOnlineMinutes(String steamId, LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        LocalDateTime now = LocalDateTime.now();

        List<OnlineStatusTracker> rows = new ArrayList<>();
        repository.findFirstBySteam64idAndDatetimeLessThanOrderByDatetimeDesc(steamId, start).ifPresent(rows::add);
        rows.addAll(repository.findAllBySteam64idAndDatetimeGreaterThanEqualOrderByDatetimeAsc(steamId, start));

        Map<LocalDate, Long> seconds = new TreeMap<>();
        for (int i = 0; i < rows.size(); i++) {
            OnlineStatusTracker row = rows.get(i);
            if (row.getPersonaState() == 0) {
                continue;
            }
            LocalDateTime spanStart = row.getDatetime().isBefore(start) ? start : row.getDatetime();
            LocalDateTime next = i + 1 < rows.size() ? rows.get(i + 1).getDatetime() : now;
            LocalDateTime spanEnd = next.isAfter(end) ? end : next;
            while (spanStart.isBefore(spanEnd)) {
                LocalDateTime midnight = spanStart.toLocalDate().plusDays(1).atStartOfDay();
                LocalDateTime cut = midnight.isBefore(spanEnd) ? midnight : spanEnd;
                seconds.merge(spanStart.toLocalDate(), Duration.between(spanStart, cut).getSeconds(), Long::sum);
                spanStart = cut;
            }
        }

        List<OnlineStatusDay> result = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            result.add(new OnlineStatusDay(day, (int) (seconds.getOrDefault(day, 0L) / 60)));
        }
        return result;
    }

    /**
     * When the profile was last seen online: now if currently online, otherwise when it last went offline.
     */
    public Optional<LocalDateTime> lastOnline(String steamId) {
        return repository.findFirstBySteam64idOrderByDatetimeDesc(steamId).map(last ->
                last.getPersonaState() != 0 ? LocalDateTime.now() : last.getDatetime());
    }
}
