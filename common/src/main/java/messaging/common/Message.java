package messaging.common;

public record Message(String sender, String recipient, String payload) {

public static Message to(String recipient, String payload) {
        return new Message(null, recipient, payload);
        }
        }