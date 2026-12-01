package tcpecho.daemon;

import tcpecho.common.JsonConnection;
import tcpecho.common.Message;

import java.io.IOException;
import java.net.Socket;
import java.util.logging.Logger;

final class ClientHandler {
    static void handle(Socket socket, Logger log) {
        String client = String.valueOf(socket.getRemoteSocketAddress());
        log.info("Połączył się klient " + client);

        try (socket;
             JsonConnection connection = new JsonConnection(socket)) {

            Message message;

            while ((message = connection.read()) != null) {
                if (message.recipient() == null
                        || message.recipient().isBlank()) {
                    log.warning("Klient " + client
                            + " wysłał wiadomość bez adresata: " + message);
                    continue;
                }

                log.info("Odebrano od " + client + ": " + message);
                connection.send(message);
            }
        } catch (IOException e) {
            log.warning("Błąd obsługi klienta " + client + ": "
                    + e.getMessage());
        }

        log.info("Klient " + client + " rozłączył się");
    }
}