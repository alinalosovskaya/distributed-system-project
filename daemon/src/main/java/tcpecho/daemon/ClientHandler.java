package tcpecho.daemon;

import tcpecho.common.JsonConnection;
import tcpecho.common.Message;

import java.io.IOException;
import java.net.Socket;

final class ClientHandler {
    static void handle(Socket socket) {
        try (socket;
             JsonConnection connection = new JsonConnection(socket)) {

            Message message;

            while ((message = connection.read()) != null) {
                System.out.println("Odebrano: " + message);
                connection.send(message);
            }
        } catch (IOException e) {
            System.err.println(
                    "Błąd obsługi klienta: " + e.getMessage());
        }
    }
}