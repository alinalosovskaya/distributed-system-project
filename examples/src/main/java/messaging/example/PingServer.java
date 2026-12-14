package messaging.example;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Message;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Ping serwer: przykładowy klient, który odsyła każdą odebraną wiadomość
 * do jej nadawcy (z taką samą treścią).
 */
public class PingServer {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Użycie: PingServer <plik konfiguracyjny> <adres klienta>");
            System.exit(1);
        }

        try (MsgApi api = new MsgApi(Path.of(args[0]), args[1])) {
            System.out.println("Ping serwer działa pod adresem " + api.address() + " (Ctrl+C kończy)");

            while (true) {
                Message received = api.receive();

                // Wiadomość od samego siebie odesłana do siebie wracałaby w nieskończoność.
                if (received.sender() == null || received.sender().equals(api.address())) {
                    System.out.println("Pominięto wiadomość bez nadawcy lub od samego siebie: " + received);
                    continue;
                }

                SendResult result = api.send(Message.to(received.sender(), received.payload()));

                if (result.isSuccess()) {
                    System.out.println("Odesłano do " + received.sender() + ": " + received.payload());
                } else {
                    System.err.println("Nie udało się odesłać [" + result.code() + "]: " + result.errorMessage());
                }
            }
        }
    }
}