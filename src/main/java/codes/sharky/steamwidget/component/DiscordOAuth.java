package codes.sharky.steamwidget.component;

import tools.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Discord's OAuth2 authorization-code flow: builds the authorize URL and, on the callback, turns the
 * code into the Discord user and (for logins) the Steam ID from their verified Steam connection.
 * The access token only lives for the duration of {@link #fetchUser}; it is never stored or logged.
 */
@Component
@Slf4j
public class DiscordOAuth {

    private static final String AUTHORIZE_URL = "https://discord.com/oauth2/authorize";
    private static final String TOKEN_URL = "https://discord.com/api/oauth2/token";
    private static final String USER_URL = "https://discord.com/api/v10/users/@me";
    private static final String CONNECTIONS_URL = "https://discord.com/api/v10/users/@me/connections";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Pattern STEAM64 = Pattern.compile("\\d{17}");

    /** {@code steamId} is empty when connections were not requested or none was acceptable. */
    public record DiscordUser(String id, String displayName, Optional<String> steamId) {
    }

    private final RestClient restClient;
    private final String clientId;
    private final String clientSecret;

    @Autowired
    public DiscordOAuth(@Value("${discord.client-id:}") String clientId,
                        @Value("${discord.client-secret:}") String clientSecret) {
        this(RestClient.builder().requestFactory(timeoutFactory()), clientId, clientSecret);
    }

    DiscordOAuth(RestClient.Builder builder, String clientId, String clientSecret) {
        this.restClient = builder.build();
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
    }

    private static JdkClientHttpRequestFactory timeoutFactory() {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
        factory.setReadTimeout(TIMEOUT);
        return factory;
    }

    public boolean enabled() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    public String authorizeUrl(String redirectUri, String state, boolean withConnections) {
        // Template variables are encoded strictly, so ':' and '/' in the redirect URI become %3A and %2F.
        return UriComponentsBuilder.fromUriString(AUTHORIZE_URL)
                .queryParam("client_id", "{clientId}")
                .queryParam("response_type", "code")
                .queryParam("scope", "{scope}")
                .queryParam("state", "{state}")
                .queryParam("redirect_uri", "{redirectUri}")
                .encode()
                .buildAndExpand(clientId, withConnections ? "identify connections" : "identify", state, redirectUri)
                .toUriString();
    }

    /** Exchanges the code and loads the user; empty on any failure. */
    public Optional<DiscordUser> fetchUser(String code, String redirectUri, boolean withConnections) {
        try {
            String accessToken = exchange(code, redirectUri);
            if (accessToken == null) {
                return Optional.empty();
            }
            JsonNode user = get(USER_URL, accessToken);
            String id = text(user, "id");
            if (id == null) {
                return Optional.empty();
            }
            String name = text(user, "global_name");
            if (name == null) {
                name = text(user, "username");
            }
            Optional<String> steamId = withConnections
                    ? pickSteamId(get(CONNECTIONS_URL, accessToken))
                    : Optional.empty();
            return Optional.of(new DiscordUser(id, name, steamId));
        } catch (RuntimeException e) {
            log.warn("Discord sign-in failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /** The first verified Steam connection with a Steam64 ID, if any. */
    static Optional<String> pickSteamId(JsonNode connections) {
        if (connections == null || !connections.isArray()) {
            return Optional.empty();
        }
        for (JsonNode connection : connections) {
            String id = text(connection, "id");
            if ("steam".equals(text(connection, "type"))
                    && connection.path("verified").asBoolean(false)
                    && id != null && STEAM64.matcher(id).matches()) {
                return Optional.of(id);
            }
        }
        return Optional.empty();
    }

    private String exchange(String code, String redirectUri) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        JsonNode response = restClient.post().uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(JsonNode.class);
        return text(response, "access_token");
    }

    private JsonNode get(String url, String accessToken) {
        return restClient.get().uri(url)
                .header("Authorization", "Bearer " + accessToken)
                .retrieve()
                .body(JsonNode.class);
    }

    private static String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() || value.asString().isBlank() ? null : value.asString();
    }
}
