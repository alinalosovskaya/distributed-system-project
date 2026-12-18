package messaging.common;

import java.util.UUID;

public final class AddressGenerator {
    private AddressGenerator() {}

    public static String generate() {
        return UUID.randomUUID().toString();
    }

    public static void main(String[] args) {
        if (args.length > 1) {
            System.err.println("Użycie: AddressGenerator [domena]");
            System.exit(1);
        }
        String local = generate();
        System.out.println(args.length == 0 ? local : new Address(local, args[0]));
    }
}
