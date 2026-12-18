package messaging.daemon;

import messaging.common.Message;
import messaging.common.Peer;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.LinkedBlockingDeque;

/** Jedna kolejka FIFO dla jednego endpointu, także gdy prowadzi on do kilku domen. */
public final class PeerOutbox {
    private final Peer peer;
    private final LinkedBlockingDeque<Message> pending = new LinkedBlockingDeque<>();

    PeerOutbox(Peer peer) {
        this.peer = peer;
    }

    public Peer peer() {
        return peer;
    }

    void enqueue(Message message) {
        pending.addLast(Objects.requireNonNull(message));
    }

    public int pendingCount() {
        return pending.size();
    }

    /**
     * Wywoływane w pętli wątku wysyłania z zadania 24, po zestawieniu połączenia.
     * Przy braku wiadomości czeka; przerwanie budzi oczekiwanie.
     * Nieudany zapis przywraca wiadomość na początek kolejki, przed nowsze wiadomości.
     * Blokada dotyczy tylko odbiorców tej kolejki; dodawanie wiadomości jej nie wymaga.
     */
    public synchronized void forwardNext(Sender sender) throws IOException, InterruptedException {
        Objects.requireNonNull(sender);
        Message next = pending.takeFirst();
        boolean sent = false;
        try {
            sender.send(next);
            sent = true;
        } finally {
            if (!sent) {
                pending.addFirst(next);
            }
        }
    }

    @FunctionalInterface
    public interface Sender {
        void send(Message message) throws IOException;
    }
}
