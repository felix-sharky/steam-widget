package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.model.PushPrefs;
import codes.sharky.steamwidget.service.PushRegistrationService;
import codes.sharky.steamwidget.service.RequestIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Device registration and notification preferences for the native apps. Requires a signed-in caller. */
@RestController
public class PushController {

    private static final Pattern EXPO_TOKEN = Pattern.compile("^Expo(nent)?PushToken\\[[^\\]\\s]+\\]$");
    private static final Set<String> PLATFORMS = Set.of("ios", "android");

    private final PushRegistrationService service;

    public PushController(PushRegistrationService service) {
        this.service = service;
    }

    public record RegisterRequest(String expoPushToken, String platform) {
    }

    @PostMapping("/api/push/register")
    public ResponseEntity<Void> register(@RequestBody RegisterRequest body, HttpServletRequest request) {
        Optional<String> steamId = RequestIdentity.steamId(request);
        if (steamId.isEmpty()) {
            return ResponseEntity.status(401).build();
        }
        if (body == null || body.expoPushToken() == null || !EXPO_TOKEN.matcher(body.expoPushToken()).matches()
                || body.platform() == null || !PLATFORMS.contains(body.platform())) {
            return ResponseEntity.badRequest().build();
        }
        service.register(steamId.get(), body.expoPushToken(), body.platform());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/push/register")
    public ResponseEntity<Void> unregister(@RequestParam String token, HttpServletRequest request) {
        Optional<String> steamId = RequestIdentity.steamId(request);
        if (steamId.isEmpty()) {
            return ResponseEntity.status(401).build();
        }
        return service.unregister(steamId.get(), token)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @GetMapping("/api/push/prefs")
    public ResponseEntity<PushPrefs> getPrefs(HttpServletRequest request) {
        return RequestIdentity.steamId(request)
                .map(id -> ResponseEntity.ok(service.prefsFor(id)))
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    @PutMapping("/api/push/prefs")
    public ResponseEntity<Void> updatePrefs(@RequestBody PushPrefs prefs, HttpServletRequest request) {
        Optional<String> steamId = RequestIdentity.steamId(request);
        if (steamId.isEmpty()) {
            return ResponseEntity.status(401).build();
        }
        service.updatePrefs(steamId.get(), prefs);
        return ResponseEntity.noContent().build();
    }
}
