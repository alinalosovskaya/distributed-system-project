package messaging.example;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Message;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class AsyncDemoClient {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("Użycie: AsyncDemoClient <plik konfiguracyjny klienta>");
            System.exit(1);
        }

        Path config = Path.of(args[0]);
        try (MsgApi a = new MsgApi(config); MsgApi b = new MsgApi(config)) {
            System.out.println("Adres A: " + a.address());
            System.out.println("Adres B: " + b.address());
            ExecutorService receivers = Executors.newFixedThreadPool(2);

            try {
                Future<Message> forA = receivers.submit(() -> a.receive(5000));
                Future<Message> forB = receivers.submit(() -> b.receive(5000));

                checkSend(a.send(Message.to(b.address(), "Wiadomość od A")));
                checkSend(b.send(Message.to(a.address(), "Wiadomość od B")));

                Message receivedByA = forA.get(6, TimeUnit.SECONDS);
                Message receivedByB = forB.get(6, TimeUnit.SECONDS);
                checkMessage(receivedByA, b.address(), a.address(), "Wiadomość od B");
                checkMessage(receivedByB, a.address(), b.address(), "Wiadomość od A");
                System.out.println("A odebrał: " + receivedByA.payload());
                System.out.println("B odebrał: " + receivedByB.payload());

                try {
                    a.receive(1000);
                    throw new IOException("Oczekiwano timeoutu dla pustej kolejki.");
                } catch (TimeoutException expected) {
                    System.out.println("Timeout po 1000 ms: brak wiadomości.");
                }

                checkSend(b.send(Message.to(a.address(), "Połączenie nadal działa")));
                Message afterTimeout = a.receive(5000);
                checkMessage(afterTimeout, b.address(), a.address(), "Połączenie nadal działa");
                System.out.println("Po timeout: " + afterTimeout.payload());
            } finally {
                receivers.shutdownNow();
            }
        }
    }

    private static void checkSend(SendResult result) throws IOException {
        if (!result.isSuccess()) {
            throw new IOException("Błąd wysyłania [" + result.code() + "]: " + result.errorMessage());
        }
    }

    private static void checkMessage(Message actual, String sender, String recipient, String payload)
            throws IOException {
        if (!new Message(sender, recipient, payload).equals(actual)) {
            throw new IOException("Niepoprawna wiadomość: " + actual);
        }
    }
}
