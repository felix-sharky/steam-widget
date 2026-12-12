package codes.sharky.steamwidget.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpoPushGatewayTests {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void deviceNotRegisteredTickets_marksOnlyThoseTokensInvalid() throws Exception {
        var response = mapper.readTree("""
                {"data":[
                  {"status":"ok","id":"1"},
                  {"status":"error","message":"gone","details":{"error":"DeviceNotRegistered"}},
                  {"status":"error","message":"slow down","details":{"error":"MessageRateExceeded"}}
                ]}""");
        List<String> invalid = new ArrayList<>();

        ExpoPushGateway.collectInvalid(List.of("a", "b", "c"), response, invalid);

        assertEquals(List.of("b"), invalid);
    }

    @Test
    void malformedOrMissingResponse_isIgnored() throws Exception {
        List<String> invalid = new ArrayList<>();

        ExpoPushGateway.collectInvalid(List.of("a"), null, invalid);
        ExpoPushGateway.collectInvalid(List.of("a"), mapper.readTree("{\"errors\":[]}"), invalid);

        assertTrue(invalid.isEmpty());
    }
}
