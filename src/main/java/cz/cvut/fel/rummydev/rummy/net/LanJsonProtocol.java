package cz.cvut.fel.rummydev.rummy.net;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.cvut.fel.rummydev.rummy.core.Event;

import java.io.IOException;

final class LanJsonProtocol {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private LanJsonProtocol() {
    }

    static String writeClientMessage(int senderUserId, Event event) throws IOException {
        return MAPPER.writeValueAsString(new ClientMessage(senderUserId, event));
    }

    static ClientMessage readClientMessage(String json) throws IOException {
        return MAPPER.readValue(json, ClientMessage.class);
    }

    static String writeEvent(Event event) throws IOException {
        return MAPPER.writeValueAsString(event);
    }

    static Event readEvent(String json) throws IOException {
        return MAPPER.readValue(json, Event.class);
    }

    record ClientMessage(int senderUserId, Event event) {
    }
}
