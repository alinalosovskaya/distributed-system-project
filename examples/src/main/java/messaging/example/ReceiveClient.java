package messaging.example;

import messaging.api.MsgApi;
import messaging.common.Message;

import java.io.IOException;
import java.nio.file.Path;

public class ReceiveClient {
    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Użycie: ReceiveClient <plik konfiguracyjny> <adres klienta>");
            System.exit(1);
        }

        try (MsgApi api = new MsgApi(Path.of(args[0]), args[1])) {
            System.out.println("Adres klienta: " + api.address() + " (Ctrl+C kończy)");

            while (true) {
                Message message = api.receive();
                System.out.println("Od " + message.sender() + ": " + message.payload());
            }
        }
    }
}