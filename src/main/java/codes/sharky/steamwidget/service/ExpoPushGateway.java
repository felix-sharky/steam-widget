package codes.sharky.steamwidget.service;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Sends notifications through the Expo push service (which relays to APNs and FCM). */
@Component
@Slf4j
public class ExpoPushGateway implements PushGateway {

    private static final String SEND_URL = "https://exp.host/--/api/v2/push/send";
    private static final int BATCH_SIZE = 100;

    private final RestClient restClient = RestClient.create();

    @Override
    public List<String> send(List<String> tokens, String title, String body, Map<String, String> data) {
        List<String> invalid = new ArrayList<>();
        for (int from = 0; from < tokens.size(); from += BATCH_SIZE) {
            List<String> batch = tokens.subList(from, Math.min(from + BATCH_SIZE, tokens.size()));
            List<Map<String, Object>> messages = batch.stream()
                    .map(token -> Map.<String, Object>of("to", token, "title", title, "body", body, "data", data, "sound", "default"))
                    .toList();
            JsonNode response = restClient.post().uri(SEND_URL)
                    .header("Accept", "application/json")
                    .body(messages)
                    .retrieve()
                    .body(JsonNode.class);
            collectInvalid(batch, response, invalid);
        }
        return invalid;
    }

    /** Expo answers with one ticket per message, in order; DeviceNotRegistered means the token is dead. */
    static void collectInvalid(List<String> batch, JsonNode response, List<String> invalid) {
        JsonNode tickets = response == null ? null : response.get("data");
        if (tickets == null || !tickets.isArray()) {
            return;
        }
        for (int i = 0; i < tickets.size() && i < batch.size(); i++) {
            JsonNode ticket = tickets.get(i);
            if ("error".equals(ticket.path("status").asText())
                    && "DeviceNotRegistered".equals(ticket.path("details").path("error").asText())) {
                invalid.add(batch.get(i));
            }
        }
    }
}
