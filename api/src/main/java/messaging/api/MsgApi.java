package messaging.api;

import messaging.common.Config;
import messaging.common.AddressGenerator;
import messaging.common.JsonConnection;
import messaging.common.Logs;
import messaging.common.Message;
import messaging.common.ReceiveResponse;
import messaging.common.RegistrationRequest;
import messaging.common.RegistrationResult;
import messaging.common.Request;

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
    private final String address;

    public MsgApi(Path configFile) throws IOException {
        this(Config.load(configFile));
    }

    public MsgApi(Path configFile, String address) throws IOException {
        this(Config.load(configFile), address);
    }

    public MsgApi(Config config) throws IOException {
        this(config, AddressGenerator.generate());
    }

    public MsgApi(Config config, String address) throws IOException {
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("Adres klienta nie może być pusty.");
        }

        this.address = address;
        String name = "client-" + ProcessHandle.current().pid() + "-" + COUNTER.incrementAndGet();
        log = Logs.create(config.logDir().resolve(name + ".log"), false);

        String daemonAddress = config.host() + ":" + config.port();
        log.info("Łączenie z demonem " + daemonAddress);

        try {
            socket = new Socket(config.host(), config.port());
        } catch (IOException e) {
            log.severe("Nie udało się połączyć z demonem " + daemonAddress + ": " + e);
            Logs.close(log);
            throw e;
        }

        try {
            connection = new JsonConnection(socket);
        } catch (IOException | RuntimeException e) {
            log.severe("Nie udało się zainicjować połączenia z " + daemonAddress + ": " + e);
            try {
                socket.close();
            } catch (IOException closeError) {
                e.addSuppressed(closeError);
            }
            Logs.close(log);
            throw e;
        }

        log.info("Połączono z demonem " + daemonAddress);

        try {
            connection.send(new RegistrationRequest(address));
            RegistrationResult result = connection.read(RegistrationResult.class);

            if (result == null) {
                throw new EOFException("Demon zamknął połączenie przed potwierdzeniem rejestracji.");
            }

            if (!result.isSuccess()) {
                throw new IOException("Rejestracja adresu " + address
                        + " odrzucona [" + result.code() + "]: " + result.errorMessage());
            }

            log.info("Zarejestrowano adres klienta " + address);
        } catch (IOException | RuntimeException e) {
            log.severe("Nie udało się zarejestrować adresu " + address + ": " + e);
            try {
                close();
            } catch (IOException closeError) {
                e.addSuppressed(closeError);
            }
            throw e;
        }
    }

    public String address() {
        return address;
    }

    public SendResult send(Message message) {
        if (message == null) {
            log.warning("Odrzucono wiadomość: null");
            return new SendResult(SendResult.Code.INVALID_MESSAGE, "Wiadomość nie może być null.");
        }

        if (message.recipient() == null || message.recipient().isBlank()) {
            log.warning("Odrzucono wiadomość bez adresata: " + message);
            return new SendResult(SendResult.Code.INVALID_MESSAGE, "Adresat nie może być pusty.");
        }

        Message outgoing = new Message(address, message.recipient(), message.payload());

        try {
            connection.send(Request.send(outgoing));
            log.info("Wysłano wiadomość: " + outgoing);
            return new SendResult(SendResult.Code.OK, null);
        } catch (IOException e) {
            log.severe("Nie udało się wysłać wiadomości: " + e);
            return new SendResult(SendResult.Code.IO_ERROR, "Nie udało się wysłać wiadomości: " + e.getMessage());
        }
    }

    public Message receive() throws IOException {
        try {
            while (true) {
                connection.send(Request.receive());
                ReceiveResponse response = connection.read(ReceiveResponse.class);

                if (response == null) {
                    log.warning("Demon zamknął połączenie");
                    throw new EOFException("Serwer zamknął połączenie.");
                }

                if (response.message() != null) {
                    log.info("Odebrano wiadomość: " + response.message());
                    return response.message();
                }
            }
        } catch (EOFException e) {
            throw e;
        } catch (IOException e) {
            log.severe("Błąd odbioru wiadomości: " + e);
            throw e;
        }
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