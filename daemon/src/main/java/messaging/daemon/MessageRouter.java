package messaging.daemon;

import messaging.common.Address;
import messaging.common.Message;
import messaging.common.Peer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

/** Ta sama metoda route obsługuje wiadomości od klientów i od innych demonów. */
public final class MessageRouter {
    public enum Result {
        LOCAL_DELIVERED, LOCAL_BUFFERED, REMOTE_QUEUED, UNKNOWN_DOMAIN, INVALID_MESSAGE
    }

    private final String domain;
    private final Map<String, Peer> routes;
    private final Map<Peer, PeerOutbox> outboxes;
    private final ClientRegistry clients = new ClientRegistry();
    private final Logger log;

    public MessageRouter(DaemonConfig config, Logger log) {
        domain = config.domain();
        routes = config.routes();
        this.log = log;
        Map<Peer, PeerOutbox> queues = new LinkedHashMap<>();
        for (Peer peer : routes.values()) {
            queues.computeIfAbsent(peer, PeerOutbox::new);
        }
        outboxes = Map.copyOf(queues);
    }

    public String domain() {
        return domain;
    }

    /** Pełny adres rejestracji musi należeć do domeny tego demona. */
    public String registrationAddress(String requested) {
        Address address = Address.qualify(requested, domain);
        if (!address.domain().equals(domain)) {
            throw new IllegalArgumentException("Adres rejestracji musi należeć do domeny " + domain);
        }
        return address.toString();
    }

    ClientRegistry clients() {
        return clients;
    }

    /** Moduł połączeń tworzy jednego nadawcę dla każdego endpointu z tej mapy. */
    public Map<Peer, PeerOutbox> outboxes() {
        return outboxes;
    }

    public Result route(Message message) {
        Address recipient;
        Message normalized;
        try {
            if (message == null) {
                throw new IllegalArgumentException("Brak wiadomości.");
            }
            recipient = Address.parse(message.recipient());
            // Zachowujemy pierwotnego nadawcę podczas kolejnych przekazań między demonami.
            String sender = Address.parse(message.sender()).toString();
            normalized = new Message(sender, recipient.toString(), message.payload());
        } catch (IllegalArgumentException e) {
            log.warning("Odrzucono niepoprawną wiadomość: " + e.getMessage());
            return Result.INVALID_MESSAGE;
        }

        if (recipient.domain().equals(domain)) {
            boolean delivered = clients.deliver(normalized);
            log.info((delivered ? "Dodano do lokalnej kolejki: " : "Zapisano w lokalnym buforze: ") + normalized);
            return delivered ? Result.LOCAL_DELIVERED : Result.LOCAL_BUFFERED;
        }

        Peer nextHop = routes.get(recipient.domain());
        if (nextHop == null) {
            log.warning("Usunięto wiadomość: brak trasy do domeny " + recipient.domain() + ": " + normalized);
            return Result.UNKNOWN_DOMAIN;
        }

        // Zawsze używamy tej samej kolejki. Nie ma wyścigu między sprawdzeniem
        // stanu połączenia a dodaniem wiadomości podczas reconnectu.
        PeerOutbox outbox = outboxes.get(nextHop);
        outbox.enqueue(normalized);
        log.info("Dodano do kolejki peera " + nextHop + " (oczekuje " + outbox.pendingCount() + "): " + normalized);
        return Result.REMOTE_QUEUED;
    }
}
