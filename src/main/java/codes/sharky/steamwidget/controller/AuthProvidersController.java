package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.DiscordOAuth;
import codes.sharky.steamwidget.model.AuthProviderInfo;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * Lists the sign-in methods that are configured, in display order, so the sign-in dialog and the
 * account page never hard-code them. A new provider adds one entry here.
 */
@RestController
public class AuthProvidersController {

    public record ProvidersResponse(List<AuthProviderInfo> providers) {
    }

    private final DiscordOAuth discord;

    public AuthProvidersController(DiscordOAuth discord) {
        this.discord = discord;
    }

    @GetMapping("/api/auth/providers")
    public ProvidersResponse providers() {
        List<AuthProviderInfo> providers = new ArrayList<>();
        providers.add(new AuthProviderInfo("steam", "Steam", "/steam/login", "/steam/link", true, null));
        if (discord.enabled()) {
            providers.add(new AuthProviderInfo("discord", "Discord", "/discord/login", "/discord/link", true,
                    "Needs your Steam account linked in Discord."));
        }
        return new ProvidersResponse(providers);
    }
}
