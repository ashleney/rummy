package cz.cvut.fel.rummydev.rummy.net;

public record LanDiscoveredRoom(String hostIp, int port, int playerCount, int maxPlayers, long lastSeenMillis) {
}
