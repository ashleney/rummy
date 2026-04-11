package cz.cvut.fel.rummydev.rummy.net;

/** Immutable LAN room snapshot discovered via UDP broadcast. */
public record LanDiscoveredRoom(String hostIp, int port, int playerCount, int maxPlayers, long lastSeenMillis) {
}
