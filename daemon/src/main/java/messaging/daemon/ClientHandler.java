package messaging.daemon;

import messaging.common.JsonConnection;
import messaging.common.Message;
import messaging.common.ReceiveResponse;
import messaging.common.RegistrationRequest;
import messaging.common.RegistrationResult;
import messaging.common.Request;

import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

final class ClientHandler {
    private static final long RECEIVE_WAIT_SECONDS = 1;

    static void handle(Socket socket, ClientRegistry registry, Logger log) {
        String client = String.valueOf(socket.getRemoteSocketAddress());
        log.info("Połączył się klient " + client);
        String address = null;
        BlockingQueue<Message> queue = null;

        try (socket; JsonConnection connection = new JsonConnection(socket)) {
            RegistrationRequest registration = connection.read(RegistrationRequest.class);

            if (registration == null) {
                return;
            }

            address = registration.address();

            if (address == null || address.isBlank()) {
                connection.send(new RegistrationResult(
                        RegistrationResult.Code.INVALID_ADDRESS,
                        "Adres klienta nie może być pusty."));
                log.warning("Odrzucono rejestrację klienta " + client + ": pusty adres");
                return;
            }

            queue = registry.register(address);

            if (queue == null) {
                connection.send(new RegistrationResult(
                        RegistrationResult.Code.ADDRESS_IN_USE,
                        "Adres klienta jest już używany: " + address));
                log.warning("Odrzucono rejestrację klienta " + client + ": zajęty adres " + address);
                return;
            }

            connection.send(new RegistrationResult(RegistrationResult.Code.OK, null));
            log.info("Zarejestrowano klienta " + client + " pod adresem " + address);

            Request request;
            while ((request = connection.read(Request.class)) != null) {
                if (request.type() == null) {
                    log.warning("Klient " + client + " wysłał żądanie bez typu");
                    continue;
                }

                switch (request.type()) {
                    case SEND -> handleSend(request.message(), address, client, registry, log);
                    case RECEIVE -> {
                        Message next = queue.poll(RECEIVE_WAIT_SECONDS, TimeUnit.SECONDS);
                        connection.send(new ReceiveResponse(next));

                        if (next != null) {
                            log.info("Wydano wiadomość klientowi " + address + ": " + next);
                        }
                    }
                }
            }
        } catch (IOException e) {
            log.warning("Błąd obsługi klienta " + client + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warning("Przerwano obsługę klienta " + client);
        } finally {
            if (queue != null) {
                int discarded = registry.unregister(address, queue);
                log.info("Wyrejestrowano adres " + address);

                if (discarded > 0) {
                    log.warning("Usunięto " + discarded
                            + " nieodebranych wiadomości adresata " + address);
                }
            }

            log.info("Klient " + client + " rozłączył się");
        }
    }

    private static void handleSend(Message message, String sender, String client,
                                   ClientRegistry registry, Logger log) {
        if (message == null || message.recipient() == null || message.recipient().isBlank()) {
            log.warning("Klient " + client + " wysłał wiadomość bez adresata: " + message);
            return;
        }

        Message outgoing = new Message(sender, message.recipient(), message.payload());

        if (registry.deliver(outgoing)) {
            log.info("Dodano do kolejki adresata " + outgoing.recipient() + ": " + outgoing);
        } else {
            log.warning("Usunięto wiadomość, adresat nie jest podłączony: " + outgoing);
        }
    }
}