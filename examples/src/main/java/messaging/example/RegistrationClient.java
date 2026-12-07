package messaging.example;

import messaging.api.MsgApi;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public class RegistrationClient {
    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args.length > 2) {
            System.err.println("Użycie: RegistrationClient <plik konfiguracyjny> [adres klienta]");
            System.exit(1);
        }

        Path configFile = Path.of(args[0]);

        try (MsgApi api = args.length == 2
                ? new MsgApi(configFile, args[1])
                : new MsgApi(configFile);
             BufferedReader input = new BufferedReader(
                     new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            System.out.println("Adres klienta: " + api.address());
            System.out.println("Naciśnij Enter, aby zakończyć sesję.");
            input.readLine();
        }
    }
}
