package messaging.daemon;

import messaging.common.JsonConnection;
import messaging.common.Message;
import messaging.common.RegistrationRequest;
import messaging.common.RegistrationResult;

import java.io.IOException;
import java.net.Socket;
import java.util.logging.Logger;

final class ClientHandler {
    static void handle(Socket socket, ClientRegistry registry, Logger log) {
        String client = String.valueOf(socket.getRemoteSocketAddress());
        log.info("Połączył się klient " + client);
        String address = null;
        boolean registered = false;

        try (socket; JsonConnection connection = new JsonConnection(socket)) {
            RegistrationRequest request = connection.read(RegistrationRequest.class);

            if (request == null) {
                return;
            }

            address = request.address();

            if (address == null || address.isBlank()) {
                connection.send(new RegistrationResult(
                        RegistrationResult.Code.INVALID_ADDRESS,
                        "Adres klienta nie może być pusty."));
                log.warning("Odrzucono rejestrację klienta " + client + ": pusty adres");
                return;
            }

            if (!registry.register(address, socket)) {
                connection.send(new RegistrationResult(
                        RegistrationResult.Code.ADDRESS_IN_USE,
                        "Adres klienta jest już używany: " + address));
                log.warning("Odrzucono rejestrację klienta " + client + ": zajęty adres " + address);
                return;
            }

            registered = true;
            connection.send(new RegistrationResult(RegistrationResult.Code.OK, null));
            log.info("Zarejestrowano klienta " + client + " pod adresem " + address);

            Message message;
            while ((message = connection.read()) != null) {
                if (message.recipient() == null || message.recipient().isBlank()) {
                    log.warning("Klient " + client + " wysłał wiadomość bez adresata: " + message);
                    continue;
                }

                log.info("Odebrano od " + client + ": " + message);
                connection.send(message);
            }
        } catch (IOException e) {
            log.warning("Błąd obsługi klienta " + client + ": " + e.getMessage());
        } finally {
            if (registered) {
                registry.unregister(address, socket);
                log.info("Wyrejestrowano adres " + address);
            }

            log.info("Klient " + client + " rozłączył się");
        }
    }
}
