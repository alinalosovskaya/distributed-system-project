package messaging.example;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Message;
import messaging.common.Address;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Forward serwer: przykładowy klient, który każdą odebraną wiadomość przesyła dalej
 * pod jeden wskazany adres (podany jako parametr uruchomienia). Treść zostaje bez zmian.
 */
public class ForwardServer {
    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("Użycie: ForwardServer <plik konfiguracyjny> <własny adres> <adres docelowy>");
            System.exit(1);
        }

        try (MsgApi api = new MsgApi(Path.of(args[0]), args[1])) {
            String target = Address.qualify(args[2], Address.parse(api.address()).domain()).toString();
            System.out.println("Forward serwer " + api.address() + " przesyła wiadomości na adres " + target
                    + " (Ctrl+C kończy)");

            while (true) {
                Message received = api.receive();

                // Wiadomość od adresu docelowego (np. odpowiedź ping serwera) nie jest przesyłana
                // z powrotem do niego, bo wiadomości krążyłyby w nieskończoność.
                if (target.equals(received.sender()) || api.address().equals(received.sender())) {
                    System.out.println("Pominięto wiadomość od " + received.sender() + ": " + received.payload());
                    continue;
                }

                SendResult result = api.send(Message.to(target, received.payload()));

                if (result.isSuccess()) {
                    System.out.println("Przesłano od " + received.sender() + " na " + target + ": " + received.payload());
                } else {
                    System.err.println("Nie udało się przesłać [" + result.code() + "]: " + result.errorMessage());
                }
            }
        }
    }
}
