package tcpecho.common;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public record Config(String host, int port, Path logDir) {

    public static Config load(Path file) throws IOException {
        Properties properties = new Properties();

        try (Reader reader = Files.newBufferedReader(
                file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }

        String host = properties.getProperty("host");
        String portText = properties.getProperty("port");

        if (host == null || host.isBlank()) {
            throw new IOException(
                    "Brak parametru 'host' w pliku " + file);
        }

        if (portText == null || portText.isBlank()) {
            throw new IOException(
                    "Brak parametru 'port' w pliku " + file);
        }

        int port;
        try {
            port = Integer.parseInt(portText.trim());
        } catch (NumberFormatException e) {
            throw new IOException(
                    "Niepoprawny numer portu w pliku " + file
                            + ": " + portText);
        }

        if (port < 1 || port > 65535) {
            throw new IOException(
                    "Numer portu poza zakresem 1-65535 w pliku " + file
                            + ": " + port);
        }

        Path logDir = Path.of(
                properties.getProperty("logDir", "logs").trim());

        return new Config(host.trim(), port, logDir);
    }
}