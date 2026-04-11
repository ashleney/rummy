package cz.cvut.fel.rummydev.rummy.net;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;

public final class LanAddressResolver {
    private LanAddressResolver() {
    }

    /** Returns preferred site-local IPv4 address, or loopback when none is available. */
    public static String preferredLocalHostAddress() {
        try {
            java.util.Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                    continue;
                }

                java.util.Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (!address.isLoopbackAddress() && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        return "127.0.0.1";
    }
}
