package messaging.daemon;

import java.net.Socket;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

final class ClientRegistry {
    private final ConcurrentMap<String, Socket> clients = new ConcurrentHashMap<>();

    boolean register(String address, Socket socket) {
        return clients.putIfAbsent(address, socket) == null;
    }

    void unregister(String address, Socket socket) {
        clients.remove(address, socket);
    }
}
