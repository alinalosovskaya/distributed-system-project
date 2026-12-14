package messaging.example;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Message;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeoutException;

public class SendClient {
    public static void main(String[] args) throws IOException {
        if (args.length < 3 || args.length > 4) {
            System.err.println("Użycie: SendClient <plik konfiguracyjny> <adres adresata> <treść> [czas oczekiwania na odpowiedź w ms]");
            System.exit(1);
        }

        try (MsgApi api = new MsgApi(Path.of(args[0]))) {
            SendResult result = api.send(Message.to(args[1], args[2]));

            if (!result.isSuccess()) {
                throw new IOException("Błąd wysyłania [" + result.code() + "]: " + result.errorMessage());}

            System.out.println("Wysłano z adresu " + api.address() + " do " + args[1]);

            if (args.length == 4) {
                long timeout = Long.parseLong(args[3]);

                try {
                    Message reply = api.receive(timeout);
                    System.out.println("Odpowiedź od " + reply.sender() + ": " + reply.payload());
                } catch (TimeoutException e) {
                    System.out.println("Brak odpowiedzi w ciągu " + timeout + " ms.");
                }
            }
        }
    }
}