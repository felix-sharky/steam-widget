package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.entity.TrackingProfileInsightsActivity;
import codes.sharky.steamwidget.entity.TrackingProfileInsightsGame;
import codes.sharky.steamwidget.entity.TrackingProfileInsightsPlaytime;
import codes.sharky.steamwidget.entity.TrackingProfileMonth;
import codes.sharky.steamwidget.model.OnlineStatusDay;
import codes.sharky.steamwidget.service.OnlineStatusStatsService;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.TrackingProfileService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.List;

/**
 * REST controller exposing tracking data endpoints for monthly, daily and insights aggregates.
 */
@RestController
public class TrackingProfileController {

    private final TrackingProfileService trackingProfileService;

    private final OnlineStatusStatsService onlineStatusStatsService;
    private final ProfileService profileService;

    public TrackingProfileController(TrackingProfileService trackingProfileService,
                                     OnlineStatusStatsService onlineStatusStatsService, ProfileService profileService) {
        this.trackingProfileService = trackingProfileService;
        this.onlineStatusStatsService = onlineStatusStatsService;
        this.profileService = profileService;
    }

    /**
     * Returns online minutes per day (default: last 30 days); 404 when the profile has no online tracking.
     */
    @GetMapping("/api/tracking/online/daily")
    public ResponseEntity<List<OnlineStatusDay>> onlineDaily(
            @RequestParam("steamid") String steamId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        if (!profileService.profileOnlineTrackingActive(steamId)) {
            return ResponseEntity.notFound().build();
        }
        LocalDate to = endDate != null ? endDate : LocalDate.now();
        LocalDate from = startDate != null ? startDate : to.minusDays(29);
        if (from.isAfter(to) || from.plusDays(366).isBefore(to)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(onlineStatusStatsService.dailyOnlineMinutes(steamId, from, to));
    }

    /**
     * Returns when the profile was last online; 404 when the profile has no online tracking or no data yet.
     */
    @GetMapping("/api/tracking/online/last-seen")
    public ResponseEntity<Map<String, LocalDateTime>> onlineLastSeen(@RequestParam("steamid") String steamId) {
        if (!profileService.profileOnlineTrackingActive(steamId)) {
            return ResponseEntity.notFound().build();
        }
        return onlineStatusStatsService.lastOnline(steamId)
                .map(time -> ResponseEntity.ok(Map.of("lastOnline", time)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /**
     * Returns monthly tracking aggregates for a given Steam ID.
     */
    @GetMapping("/api/tracking/profile-month")
    public ResponseEntity<List<TrackingProfileMonth>> profileMonth(
            @RequestParam("steamid") String steamId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(trackingProfileService.getTrackingProfileMonth(steamId, startDate, endDate));
    }

    /**
     * Returns daily tracking aggregates for a given Steam ID.
     */
    @GetMapping("/api/tracking/profile-date")
    public ResponseEntity<?> profileDate(
            @RequestParam("steamid") String steamId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
    ) {
        return ResponseEntity.ok(trackingProfileService.getTrackingProfileDate(steamId, startDate, endDate));
    }

    // -----------------------------------------------------------------------
    // Insights – Activity (Streaks & Activity)
    // -----------------------------------------------------------------------

    /**
     * Returns streaks-and-activity insights for a single profile.
     */
    @GetMapping("/api/tracking/insights/activity")
    public ResponseEntity<TrackingProfileInsightsActivity> insightsActivity(
            @RequestParam("steamid") String steamId
    ) {
        return trackingProfileService.getInsightsActivity(steamId);
    }

    // -----------------------------------------------------------------------
    // Insights – Playtime Stats
    // -----------------------------------------------------------------------

    /**
     * Returns playtime stats insights for a single profile.
     */
    @GetMapping("/api/tracking/insights/playtime")
    public ResponseEntity<TrackingProfileInsightsPlaytime> insightsPlaytime(
            @RequestParam("steamid") String steamId
    ) {
        return trackingProfileService.getInsightsPlaytime(steamId);
    }

    // -----------------------------------------------------------------------
    // Insights – Game Insights
    // -----------------------------------------------------------------------

    /**
     * Returns game insights for a single profile.
     */
    @GetMapping("/api/tracking/insights/games")
    public ResponseEntity<TrackingProfileInsightsGame> insightsGames(
            @RequestParam("steamid") String steamId
    ) {
        return trackingProfileService.getInsightsGame(steamId);
    }
}


