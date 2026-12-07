package messaging.common;

import com.fasterxml.jackson.annotation.JsonIgnore;

public record RegistrationResult(Code code, String errorMessage) {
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
