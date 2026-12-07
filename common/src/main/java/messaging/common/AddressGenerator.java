package messaging.common;

import java.util.UUID;

public final class AddressGenerator {
    private AddressGenerator() {
    }

    public static String generate() {
        return UUID.randomUUID().toString();
    }

    public static void main(String[] args) {
        System.out.println(generate());
    }
}