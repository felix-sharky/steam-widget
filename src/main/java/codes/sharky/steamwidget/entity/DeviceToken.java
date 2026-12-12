package codes.sharky.steamwidget.entity;

import codes.sharky.steamwidget.model.PushPrefs;
import codes.sharky.steamwidget.model.PushType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A registered native-app installation that can receive push notifications for one account. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "device_token", indexes = @Index(name = "idx_device_token_steam64id", columnList = "steam64id"))
public class DeviceToken {

    @Id
    @Column(name = "token", nullable = false)
    private String token;

    @Column(name = "steam64id", nullable = false)
    private String steam64id;

    @Column(name = "platform", nullable = false)
    private String platform;

    @Column(name = "streak_at_risk", nullable = false)
    private boolean streakAtRisk;

    @Column(name = "streak_milestone", nullable = false)
    private boolean streakMilestone;

    @Column(name = "now_playing", nullable = false)
    private boolean nowPlaying;

    @Column(name = "wrapped_ready", nullable = false)
    private boolean wrappedReady;

    @Column(name = "weekly_recap", nullable = false)
    private boolean weeklyRecap;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public DeviceToken(String token, String steam64id, String platform) {
        this.token = token;
        this.steam64id = steam64id;
        this.platform = platform;
        this.updatedAt = Instant.now();
    }

    public PushPrefs prefs() {
        return new PushPrefs(streakAtRisk, streakMilestone, nowPlaying, wrappedReady, weeklyRecap);
    }

    public void applyPrefs(PushPrefs prefs) {
        this.streakAtRisk = prefs.streakAtRisk();
        this.streakMilestone = prefs.streakMilestone();
        this.nowPlaying = prefs.nowPlaying();
        this.wrappedReady = prefs.wrappedReady();
        this.weeklyRecap = prefs.weeklyRecap();
    }

    public boolean wants(PushType type) {
        return switch (type) {
            case STREAK_AT_RISK -> streakAtRisk;
            case STREAK_MILESTONE -> streakMilestone;
            case NOW_PLAYING -> nowPlaying;
            case WRAPPED_READY -> wrappedReady;
            case WEEKLY_RECAP -> weeklyRecap;
        };
    }
}
