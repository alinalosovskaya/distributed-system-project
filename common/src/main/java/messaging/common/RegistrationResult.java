package messaging.common;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record RegistrationResult(Code code, String errorMessage, String address) {
    public RegistrationResult(Code code, String errorMessage) {
        this(code, errorMessage, null);
    }

    public enum Code {
        OK,
        INVALID_ADDRESS,
        ADDRESS_IN_USE
    }

    @JsonIgnore
    public boolean isSuccess() {
        return code == Code.OK;
    }
}
