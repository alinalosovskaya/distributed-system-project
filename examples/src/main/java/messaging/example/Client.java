package messaging.example;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Message;

import java.io.IOException;
import java.nio.file.Path;

public class Client {
    private static final String[] PAYLOADS = {
            "Zwykły tekst",
            "Cudzysłów \" i ukośnik \\",
            "Wiele\nlinii i polskie znaki: ąćęłńóśźż"
    };

    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 3) {
            System.err.println(
                    "Użycie: Client <plik konfiguracyjny> [liczba wiadomości] [adres klienta]");
            System.exit(1);
        }

        int count = args.length == 1
                ? 1
                : Integer.parseInt(args[1]);

        if (count < 1) {
            throw new IllegalArgumentException(
                    "Liczba wiadomości musi być dodatnia");
        }

        Path configFile = Path.of(args[0]);

        try (MsgApi api = args.length == 3
                ? new MsgApi(configFile, args[2])
                : new MsgApi(configFile)) {
            System.out.println("Adres klienta: " + api.address());

            for (int i = 1; i <= count; i++) {
                String payload = PAYLOADS[(i - 1) % PAYLOADS.length];
                Message message = Message.to(api.address(), payload);
                Message expected = new Message(api.address(), api.address(), payload);

                SendResult result = api.send(message);

                if (!result.isSuccess()) {
                    throw new IOException(
                            "Błąd wysyłania [" + result.code() + "]: "
                                    + result.errorMessage());
                }

                Message answer = api.receive();

                if (!expected.equals(answer)) {
                    throw new IOException(
                            "Niepoprawna odpowiedź serwera");
                }

                System.out.println(
                        "Odpowiedź " + i + ": " + answer);
            }
        }
    }
}