package codes.sharky.steamwidget.service;

import java.util.List;
import java.util.Map;

/** Delivers a notification to device tokens through an external push service. */
public interface PushGateway {

    /**
     * Sends one notification to every token.
     *
     * @return the tokens the push service reported as no longer valid, so they can be removed
     */
    List<String> send(List<String> tokens, String title, String body, Map<String, String> data);
}
