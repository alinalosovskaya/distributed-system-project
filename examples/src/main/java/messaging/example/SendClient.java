package messaging.example;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Message;

import java.io.IOException;
import java.nio.file.Path;

public class SendClient {
    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("Użycie: SendClient <plik konfiguracyjny> <adres adresata> <treść>");
            System.exit(1);
        }

        try (MsgApi api = new MsgApi(Path.of(args[0]))) {
            SendResult result = api.send(Message.to(args[1], args[2]));

            if (!result.isSuccess()) {
                throw new IOException("Błąd wysyłania [" + result.code() + "]: "
                        + result.errorMessage());
            }

            System.out.println("Wysłano z adresu " + api.address() + " do " + args[1]);
        }
    }
}