package messaging.daemon;

import messaging.common.Address;
import messaging.common.Config;
import messaging.common.Peer;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/** Konfiguracja routingu jest potrzebna demonowi, a nie klientom API. */
public record DaemonConfig(Config connection, String domain, int peerPort, Map<String, Peer> routes) {
    public DaemonConfig {
        if (connection == null) {
            throw new IllegalArgumentException("Brak konfiguracji połączenia.");
        }
        domain = Address.normalizeDomain(domain);
        if (peerPort < 1 || peerPort > 65535 || peerPort == connection.port()) {
            throw new IllegalArgumentException("peerPort musi być w zakresie 1-65535 i różnić się od portu klientów.");
        }
        Map<String, Peer> checked = new LinkedHashMap<>();
        for (Map.Entry<String, Peer> entry : routes.entrySet()) {
            String destination = Address.normalizeDomain(entry.getKey());
            Peer peer = entry.getValue();
            if (destination.equals(domain)) {
                throw new IllegalArgumentException("Własna domena nie może występować w tablicy routingu: " + domain);
            }
            if (peer == null || peer.host() == null || peer.host().isBlank()
                    || peer.port() < 1 || peer.port() > 65535) {
                throw new IllegalArgumentException("Niepoprawny endpoint dla domeny " + destination);
            }
            if (checked.putIfAbsent(destination, peer) != null) {
                throw new IllegalArgumentException("Powtórzona domena w tablicy routingu: " + destination);
            }
        }
        routes = Map.copyOf(checked);
    }

    public static DaemonConfig load(Path file) throws IOException {
        Config connection = Config.load(file);
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        try {
            if (!properties.getProperty("peers", "").isBlank()) {
                throw new IllegalArgumentException("Listę peers należy zastąpić wpisami route.<domena>=host:port.");
            }
            int peerPort = Integer.parseInt(properties.getProperty("peerPort", "").trim());
            Map<String, Peer> routes = new LinkedHashMap<>();
            for (String key : properties.stringPropertyNames()) {
                if (key.startsWith("route.")) {
                    routes.put(key.substring("route.".length()), parsePeer(properties.getProperty(key)));
                }
            }
            return new DaemonConfig(connection, properties.getProperty("domain"), peerPort, routes);
        } catch (IllegalArgumentException e) {
            throw new IOException("Niepoprawna konfiguracja demona w " + file + ": " + e.getMessage(), e);
        }
    }

    private static Peer parsePeer(String value) {
        String text = value.trim();
        int separator = text.lastIndexOf(':');
        if (separator <= 0 || separator == text.length() - 1) {
            throw new IllegalArgumentException("Oczekiwano endpointu host:port: " + value);
        }
        String host = text.substring(0, separator).trim().toLowerCase(java.util.Locale.ROOT);
        // Adresy IPv6 zapisujemy jako [adres]:port, nazwy DNS i IPv4 jako host:port.
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        } else if (host.indexOf(':') >= 0) {
            throw new IllegalArgumentException("Adres IPv6 wymaga nawiasów kwadratowych: " + value);
        }
        if (host.isBlank() || host.chars().anyMatch(Character::isWhitespace)
                || host.indexOf('/') >= 0 || host.indexOf('@') >= 0) {
            throw new IllegalArgumentException("Niepoprawny host: " + host);
        }
        return new Peer(host, Integer.parseInt(text.substring(separator + 1).trim()));
    }
}
