package codes.sharky.steamwidget.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * One change of a profile's Steam persona state (0 = offline, anything else = online in some form).
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "online_status_tracker", indexes = @Index(name = "idx_online_status_steam_datetime", columnList = "steam64id, datetime"))
public class OnlineStatusTracker {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "steam64id", nullable = false)
    private String steam64id;

    @Column(name = "persona_state", nullable = false)
    private Integer personaState;

    @Column(name = "datetime", nullable = false)
    private LocalDateTime datetime = LocalDateTime.now();

    public OnlineStatusTracker(String steam64id, Integer personaState, LocalDateTime datetime) {
        this.steam64id = steam64id;
        this.personaState = personaState;
        this.datetime = datetime;
    }
}
