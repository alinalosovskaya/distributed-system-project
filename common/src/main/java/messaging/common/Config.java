package messaging.common;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public record Config(String host, int port, Path logDir, List<Peer> peers) {

    public static Config load(Path file) throws IOException {
        Properties properties = new Properties();

        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }

        String host = properties.getProperty("host");
        String portText = properties.getProperty("port");

        if (host == null || host.isBlank()) {
            throw new IOException("Brak parametru 'host' w pliku " + file);
        }

        if (portText == null || portText.isBlank()) {
            throw new IOException("Brak parametru 'port' w pliku " + file);
        }

        int port = parsePort(portText, file);
        Path logDir = Path.of(properties.getProperty("logDir", "logs").trim());
        List<Peer> peers = parsePeers(properties.getProperty("peers", ""), file);

        return new Config(host.trim(), port, logDir, peers);
    }

    private static List<Peer> parsePeers(String text, Path file) throws IOException {
        List<Peer> peers = new ArrayList<>();

        for (String entry : text.split(",")) {
            String item = entry.trim();

            if (item.isEmpty()) {
                continue;
            }

            int separator = item.lastIndexOf(':');

            if (separator <= 0 || separator == item.length() - 1) {
                throw new IOException("Niepoprawny peer w pliku " + file
                        + " (oczekiwano host:port): " + item);
            }

            String peerHost = item.substring(0, separator).trim();
            int peerPort = parsePort(item.substring(separator + 1), file);
            peers.add(new Peer(peerHost, peerPort));
        }

        return List.copyOf(peers);
    }

    private static int parsePort(String text, Path file) throws IOException {
        int port;

        try {
            port = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IOException("Niepoprawny numer portu w pliku " + file + ": " + text.trim());
        }

        if (port < 1 || port > 65535) {
            throw new IOException("Numer portu poza zakresem 1-65535 w pliku " + file + ": " + port);
        }

        return port;
    }
}