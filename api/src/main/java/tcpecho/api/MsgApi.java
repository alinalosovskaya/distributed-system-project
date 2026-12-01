package tcpecho.api;

import tcpecho.common.Config;
import tcpecho.common.JsonConnection;
import tcpecho.common.Logs;
import tcpecho.common.Message;

import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class MsgApi implements AutoCloseable {
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private final Logger log;
    private final Socket socket;
    private final JsonConnection connection;

    public MsgApi(Path configFile) throws IOException {
        this(Config.load(configFile));
    }

    public MsgApi(Config config) throws IOException {
        String name = "client-" + ProcessHandle.current().pid()
                + "-" + COUNTER.incrementAndGet();
        log = Logs.create(config.logDir().resolve(name + ".log"), false);

        String address = config.host() + ":" + config.port();
        log.info("Łączenie z demonem " + address);

        try {
            socket = new Socket(config.host(), config.port());
        } catch (IOException e) {
            log.severe("Nie udało się połączyć z demonem " + address
                    + ": " + e);
            Logs.close(log);
            throw e;
        }

        try {
            connection = new JsonConnection(socket);
        } catch (IOException | RuntimeException e) {
            log.severe("Nie udało się zainicjować połączenia z "
                    + address + ": " + e);
            try {
                socket.close();
            } catch (IOException closeError) {
                e.addSuppressed(closeError);
            }
            Logs.close(log);
            throw e;
        }

        log.info("Połączono z demonem " + address);
    }

    public SendResult send(Message message) {
        if (message == null) {
            log.warning("Odrzucono wiadomość: null");
            return new SendResult(
                    SendResult.Code.INVALID_MESSAGE,
                    "Wiadomość nie może być null.");
        }

        if (message.recipient() == null || message.recipient().isBlank()) {
            log.warning("Odrzucono wiadomość bez adresata: " + message);
            return new SendResult(
                    SendResult.Code.INVALID_MESSAGE,
                    "Adresat nie może być pusty.");
        }

        try {
            connection.send(message);
            log.info("Wysłano wiadomość: " + message);
            return new SendResult(SendResult.Code.OK, null);
        } catch (IOException e) {
            log.severe("Nie udało się wysłać wiadomości: " + e);
            return new SendResult(
                    SendResult.Code.IO_ERROR,
                    "Nie udało się wysłać wiadomości: "
                            + e.getMessage());
        }
    }

    public Message receive() throws IOException {
        Message message;

        try {
            message = connection.read();
        } catch (IOException e) {
            log.severe("Błąd odbioru wiadomości: " + e);
            throw e;
        }

        if (message == null) {
            log.warning("Demon zamknął połączenie");
            throw new EOFException(
                    "Serwer zamknął połączenie.");
        }

        log.info("Odebrano wiadomość: " + message);
        return message;
    }

    @Override
    public void close() throws IOException {
        try (socket) {
            connection.close();
        } finally {
            log.info("Połączenie zamknięte");
            Logs.close(log);
        }
    }
}