package messaging.daemon;

import messaging.common.Message;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Rejestr podłączonych klientów: dla każdego adresu przechowuje kolejkę wiadomości (FIFO).
 * Dodatkowo ma wspólny bufor wiadomości, których adresaci nie byli zarejestrowani w chwili nadania.
 * Gdy taki adres się zarejestruje, jego wiadomości są przenoszone z bufora do jego kolejki.
 *
 * Metody są synchronized, aby przeniesienie z bufora podczas rejestracji nie mogło się
 * przeplatać z dodawaniem nowych wiadomości (dzięki temu zachowana jest kolejność wiadomości).
 * Bufor na razie nie ma ograniczenia rozmiaru ani czasu przechowywania.
 */
final class ClientRegistry {
    private final ConcurrentMap<String, BlockingQueue<Message>> queues = new ConcurrentHashMap<>();
    private final List<Message> buffer = new ArrayList<>();

    /** Rejestruje adres. Zwraca jego kolejkę (z wiadomościami z bufora) albo null, gdy adres jest zajęty. */
    synchronized BlockingQueue<Message> register(String address) {
        if (queues.containsKey(address)) {
            return null;
        }

        BlockingQueue<Message> queue = new LinkedBlockingQueue<>();

        Iterator<Message> iterator = buffer.iterator();
        while (iterator.hasNext()) {
            Message buffered = iterator.next();
            if (address.equals(buffered.recipient())) {
                queue.add(buffered);
                iterator.remove();
            }
        }

        queues.put(address, queue);
        return queue;
    }

    /** Zwraca true, gdy wiadomość trafiła do kolejki podłączonego adresata, false, gdy trafiła do bufora. */
    synchronized boolean deliver(Message message) {
        BlockingQueue<Message> queue = queues.get(message.recipient());

        if (queue == null) {
            buffer.add(message);
            return false;
        }

        queue.add(message);
        return true;
    }

    synchronized int unregister(String address, BlockingQueue<Message> queue) {
        queues.remove(address, queue);
        return queue.size();
    }
}