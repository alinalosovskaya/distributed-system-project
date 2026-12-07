package messaging.common;

public record Peer(String host, int port) {

    @Override
    public String toString() {
        return host + ":" + port;
    }
}