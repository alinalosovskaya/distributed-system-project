package tcpecho.example;

import tcpecho.api.MsgApi;
import tcpecho.api.SendResult;
import tcpecho.common.Config;
import tcpecho.common.Message;

import java.io.IOException;

public class Client {
    private static final String[] PAYLOADS = {
            "Zwykły tekst",
            "Cudzysłów \" i ukośnik \\",
            "Wiele\nlinii i polskie znaki: ąćęłńóśźż"
    };

    public static void main(String[] args) throws IOException {
        int count = args.length == 0
                ? 1
                : Integer.parseInt(args[0]);

        if (count < 1) {
            throw new IllegalArgumentException(
                    "Liczba wiadomości musi być dodatnia");
        }

        try (MsgApi api = new MsgApi(Config.HOST, Config.PORT)) {
            for (int i = 1; i <= count; i++) {
                String payload = PAYLOADS[(i - 1) % PAYLOADS.length];
                Message message = new Message("Administrator", payload);

                SendResult result = api.send(message);

                if (!result.isSuccess()) {
                    throw new IOException(
                            "Błąd wysyłania [" + result.code() + "]: "
                                    + result.errorMessage());
                }

                Message answer = api.receive();

                if (!message.equals(answer)) {
                    throw new IOException(
                            "Niepoprawna odpowiedź serwera");
                }

                System.out.println(
                        "Odpowiedź " + i + ": " + answer);
            }
        }
    }
}