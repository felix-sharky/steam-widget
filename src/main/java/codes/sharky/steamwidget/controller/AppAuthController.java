package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.RequestIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/** Token endpoints for the native apps (the login redirect itself lives in SteamOpenIDController). */
@RestController
public class AppAuthController {

    private final AppAuthService appAuthService;

    public AppAuthController(AppAuthService appAuthService) {
        this.appAuthService = appAuthService;
    }

    public record ExchangeRequest(String code) {
    }

    public record TokenResponse(String token, String steamId, Instant expiresAt) {
    }

    @PostMapping("/api/session/token")
    public ResponseEntity<TokenResponse> exchange(@RequestBody ExchangeRequest body) {
        return appAuthService.exchange(body == null ? null : body.code())
                .map(issued -> ResponseEntity.ok(new TokenResponse(issued.token(), issued.steamId(), issued.expiresAt())))
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    @DeleteMapping("/api/session/token")
    public ResponseEntity<Void> revoke(HttpServletRequest request) {
        appAuthService.revoke(RequestIdentity.bearerToken(request));
        return ResponseEntity.noContent().build();
    }
}
