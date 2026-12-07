package messaging.daemon;

import messaging.common.Message;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingQueue;

final class ClientRegistry {
    private final ConcurrentMap<String, BlockingQueue<Message>> queues = new ConcurrentHashMap<>();

    BlockingQueue<Message> register(String address) {
        BlockingQueue<Message> queue = new LinkedBlockingQueue<>();
        return queues.putIfAbsent(address, queue) == null ? queue : null;
    }

    boolean deliver(Message message) {
        BlockingQueue<Message> queue = queues.get(message.recipient());

        if (queue == null) {
            return false;
        }

        queue.add(message);
        return true;
    }

    int unregister(String address, BlockingQueue<Message> queue) {
        queues.remove(address, queue);
        return queue.size();
    }
}