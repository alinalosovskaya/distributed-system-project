package messaging.common;

public record Request(Type type, Message message) {
public enum Type {
    SEND,
    RECEIVE
}

    public static Request send(Message message) {
        return new Request(Type.SEND, message);
    }

    public static Request receive() {
        return new Request(Type.RECEIVE, null);
    }
}