package messaging.common;

import java.util.Locale;

/** Adres logiczny: część lokalna jest rozróżniana wielkością liter, domena nie. */
public record Address(String local, String domain) {
    public Address {
        if (local == null || local.isBlank()) {
            throw new IllegalArgumentException("Brak lokalnej części adresu.");
        }
        local = local.trim();
        if (local.indexOf('@') >= 0 || local.codePoints().anyMatch(
                c -> Character.isWhitespace(c) || Character.isISOControl(c))) {
            throw new IllegalArgumentException("Niepoprawna lokalna część adresu: " + local);
        }
        domain = normalizeDomain(domain);
    }

    public static String normalizeDomain(String domain) {
        if (domain == null || !domain.trim().matches("[A-Za-z0-9][A-Za-z0-9._-]*")) {
            throw new IllegalArgumentException("Niepoprawna domena: " + domain);
        }
        return domain.trim().toLowerCase(Locale.ROOT);
    }

    public static Address parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Adres nie może być pusty.");
        }
        String value = text.trim();
        int separator = value.indexOf('@');
        if (separator <= 0 || separator != value.lastIndexOf('@')) {
            throw new IllegalArgumentException("Oczekiwano adresu w formacie adres_lokalny@domena: " + text);
        }
        return new Address(value.substring(0, separator), value.substring(separator + 1));
    }

    /** Krótki adres uzupełniamy domeną lokalnego demona. */
    public static Address qualify(String text, String localDomain) {
        return text != null && text.indexOf('@') >= 0
                ? parse(text) : new Address(text, localDomain);
    }

    @Override
    public String toString() {
        return local + "@" + domain;
    }
}
