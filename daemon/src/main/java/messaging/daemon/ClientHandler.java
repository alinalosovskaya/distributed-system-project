package messaging.daemon;

import messaging.common.JsonConnection;
import messaging.common.Message;
import messaging.common.ProtocolPacket;
import messaging.common.RegistrationResult;

import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.logging.Logger;

final class ClientHandler {
    static void handle(Socket socket, ClientRegistry registry, Logger log) {
        String client = String.valueOf(socket.getRemoteSocketAddress());
        log.info("Połączył się klient " + client);
        String address = null;
        BlockingQueue<Message> queue = null;
        Thread writerThread = null;

        try (socket; JsonConnection connection = new JsonConnection(socket)) {
            ProtocolPacket first = connection.readPacket();
            if (first == null) {
                return;
            }
            if (first.type() != ProtocolPacket.Type.REGISTER) {
                throw new IOException("Pierwszy pakiet klienta musi mieć typ REGISTER.");
            }

            address = first.registrationRequest().address();
            if (address == null || address.isBlank()) {
                log.warning("Odrzucono rejestrację klienta " + client + ": pusty adres");
                connection.send(ProtocolPacket.registered(new RegistrationResult(
                        RegistrationResult.Code.INVALID_ADDRESS, "Adres klienta nie może być pusty.")));
                return;
            }

            queue = registry.register(address);
            if (queue == null) {
                log.warning("Odrzucono rejestrację klienta " + client + ": zajęty adres " + address);
                connection.send(ProtocolPacket.registered(new RegistrationResult(
                        RegistrationResult.Code.ADDRESS_IN_USE,
                        "Adres klienta jest już używany: " + address)));
                return;
            }

            connection.send(ProtocolPacket.registered(
                    new RegistrationResult(RegistrationResult.Code.OK, null)));
            log.info("Zarejestrowano klienta " + client + " pod adresem " + address);
            if (!queue.isEmpty()) {
                log.info("Przeniesiono z bufora " + queue.size() + " wiadomości dla adresu " + address);
            }

            BlockingQueue<Message> outgoing = queue;
            String registeredAddress = address;
            writerThread = new Thread(
                    () -> writeLoop(socket, connection, outgoing, registeredAddress, log),
                    "msg-daemon-writer-" + address);
            writerThread.setDaemon(true);
            writerThread.start();

            ProtocolPacket packet;
            while ((packet = connection.readPacket()) != null) {
                if (packet.type() != ProtocolPacket.Type.MESSAGE) {
                    throw new IOException("Nieoczekiwany pakiet klienta: " + packet.type());
                }
                handleSend(packet.message(), address, client, registry, log);
            }
        } catch (IOException e) {
            log.warning("Błąd obsługi klienta " + client + ": " + e.getMessage());
        } finally {
            if (queue != null) {
                int discarded = registry.unregister(address, queue);
                log.info("Wyrejestrowano adres " + address);
                if (discarded > 0) {
                    log.warning("Usunięto " + discarded + " nieodebranych wiadomości adresata " + address);
                }
            }

            if (writerThread != null) {
                writerThread.interrupt();
                awaitWriterShutdown(writerThread);
            }
            log.info("Klient " + client + " rozłączył się");
        }
    }

    private static void writeLoop(Socket socket, JsonConnection connection,
                                  BlockingQueue<Message> queue, String address, Logger log) {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                Message next = queue.take();
                connection.send(ProtocolPacket.message(next));
                log.info("Przesłano wiadomość do klienta " + address + ": " + next);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.warning("Błąd wysyłania do klienta " + address + ": " + e.getMessage());
        } finally {
            try {
                socket.close();
            } catch (IOException e) {
                log.fine("Błąd zamykania połączenia " + address + ": " + e);
            }
        }
    }

    private static void awaitWriterShutdown(Thread writer) {
        boolean interrupted = false;
        while (writer.isAlive()) {
            try {
                writer.join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void handleSend(Message message, String sender, String client,
                                   ClientRegistry registry, Logger log) {
        if (message.recipient() == null || message.recipient().isBlank()) {
            log.warning("Klient " + client + " wysłał wiadomość bez adresata: " + message);
            return;
        }

        Message outgoing = new Message(sender, message.recipient(), message.payload());
        if (registry.deliver(outgoing)) {
            log.info("Dodano do kolejki adresata " + outgoing.recipient() + ": " + outgoing);
        } else {
            log.info("Adresat nie jest zarejestrowany, wiadomość trafiła do bufora: " + outgoing);
        }
    }
}
