package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.RequestIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Optional;

/**
 * Token endpoints for the native apps (the login redirect itself lives in SteamOpenIDController).
 * Login codes are now exchanged for account tokens; tokens issued before accounts existed keep
 * working and can be swapped for an account token with {@code POST /api/session/upgrade}.
 */
@RestController
public class AppAuthController {

    private final AppAuthService appAuthService;
    private final AccountService accountService;
    private final AccountTokenService accountTokenService;

    public AppAuthController(AppAuthService appAuthService, AccountService accountService, AccountTokenService accountTokenService) {
        this.appAuthService = appAuthService;
        this.accountService = accountService;
        this.accountTokenService = accountTokenService;
    }

    public record ExchangeRequest(String code, String deviceName) {
    }

    public record UpgradeRequest(String deviceName) {
    }

    /** {@code steamId} is null for an account without a linked Steam account. */
    public record TokenResponse(String token, String steamId, Instant expiresAt, String accountId) {
    }

    @PostMapping("/api/session/token")
    public ResponseEntity<TokenResponse> exchange(@RequestBody ExchangeRequest body) {
        return appAuthService.consumeCode(body == null ? null : body.code())
                .map(steamId -> ResponseEntity.ok(issueFor(accountService.signInWithSteam(steamId), steamId, body.deviceName())))
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    @DeleteMapping("/api/session/token")
    public ResponseEntity<Void> revoke(HttpServletRequest request) {
        String token = RequestIdentity.bearerToken(request);
        accountTokenService.revokeSecret(AccountToken.Kind.APP, token);
        appAuthService.revoke(token);
        return ResponseEntity.noContent().build();
    }

    /** Swaps a token from before accounts existed for an account token and revokes the old one. */
    @PostMapping("/api/session/upgrade")
    public ResponseEntity<TokenResponse> upgrade(HttpServletRequest request, @RequestBody(required = false) UpgradeRequest body) {
        String token = RequestIdentity.bearerToken(request);
        Optional<String> steamId = appAuthService.resolve(token);
        if (steamId.isEmpty()) {
            return ResponseEntity.status(401).build();
        }
        Account account = accountService.findOrCreateForSteam(steamId.get());
        TokenResponse issued = issueFor(account, steamId.get(), body == null ? null : body.deviceName());
        appAuthService.revoke(token);
        return ResponseEntity.ok(issued);
    }

    private TokenResponse issueFor(Account account, String steamId, String deviceName) {
        AccountTokenService.Issued issued = accountTokenService.issue(account.getId(), AccountToken.Kind.APP,
                deviceName == null || deviceName.isBlank() ? "Steam Widget app" : deviceName);
        return new TokenResponse(issued.secret(), steamId, issued.token().getExpiresAt(), account.getId().toString());
    }
}
