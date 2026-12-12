package messaging.common;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProtocolPacket(
        Type type,
        RegistrationRequest registrationRequest,
        RegistrationResult registrationResult,
        Message message) {

    public enum Type {
        REGISTER,
        REGISTER_RESULT,
        MESSAGE
    }

    public ProtocolPacket {
        if (type == null) {
            throw new IllegalArgumentException("Brak typu pakietu.");
        }

        boolean valid = switch (type) {
            case REGISTER -> registrationRequest != null && registrationResult == null && message == null;
            case REGISTER_RESULT -> registrationRequest == null && registrationResult != null && message == null;
            case MESSAGE -> registrationRequest == null && registrationResult == null && message != null;
        };

        if (!valid) {
            throw new IllegalArgumentException("Niepoprawna zawartość pakietu typu " + type);
        }
    }

    public static ProtocolPacket register(String address) {
        return new ProtocolPacket(Type.REGISTER, new RegistrationRequest(address), null, null);
    }

    public static ProtocolPacket registered(RegistrationResult result) {
        return new ProtocolPacket(Type.REGISTER_RESULT, null, result, null);
    }

    public static ProtocolPacket message(Message message) {
        return new ProtocolPacket(Type.MESSAGE, null, null, message);
    }
}
