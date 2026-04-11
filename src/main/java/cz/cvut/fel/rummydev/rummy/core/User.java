package cz.cvut.fel.rummydev.rummy.core;

/** Immutable user identity used in room and state events. */
public record User(String username, String ipAddress) {

}
