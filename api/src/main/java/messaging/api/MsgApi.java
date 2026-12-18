package messaging.api;

import messaging.common.AddressGenerator;
import messaging.common.Address;
import messaging.common.Config;
import messaging.common.JsonConnection;
import messaging.common.Logs;
import messaging.common.Message;
import messaging.common.ProtocolPacket;
import messaging.common.RegistrationResult;

import java.io.EOFException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.Socket;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

public class MsgApi implements AutoCloseable {
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private final Logger log;
    private final Socket socket;
    private final JsonConnection connection;
    private volatile String address;
    private final Thread readerThread;
    private final BlockingQueue<Incoming> incoming = new LinkedBlockingQueue<>();
    private final CompletableFuture<RegistrationResult> registration = new CompletableFuture<>();
    private final AtomicReference<IOException> termination = new AtomicReference<>();
    private final Object lifecycleLock = new Object();

    public MsgApi(Path configFile) throws IOException {
        this(Config.load(configFile));
    }

    public MsgApi(Path configFile, String address) throws IOException {
        this(Config.load(configFile), address);
    }

    public MsgApi(Config config) throws IOException {
        this(config, AddressGenerator.generate());
    }

    public MsgApi(Config config, String address) throws IOException {
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("Adres klienta nie może być pusty.");
        }

        this.address = address;
        int number = COUNTER.incrementAndGet();
        String name = "client-" + ProcessHandle.current().pid() + "-" + number;
        log = Logs.create(config.logDir().resolve(name + ".log"), false);
        String daemonAddress = config.host() + ":" + config.port();
        log.info("Łączenie z demonem " + daemonAddress);

        try {
            socket = new Socket(config.host(), config.port());
        } catch (IOException | RuntimeException e) {
            log.severe("Nie udało się połączyć z demonem " + daemonAddress + ": " + e);
            Logs.close(log);
            throw e;
        }

        try {
            connection = new JsonConnection(socket);
        } catch (IOException | RuntimeException e) {
            log.severe("Nie udało się zainicjować połączenia z " + daemonAddress + ": " + e);
            try {
                socket.close();
            } catch (IOException closeError) {
                e.addSuppressed(closeError);
            }
            Logs.close(log);
            throw e;
        }

        try {
            readerThread = new Thread(this::readLoop, "msg-api-reader-" + number);
            readerThread.setDaemon(true);
            readerThread.start();
        } catch (RuntimeException | Error e) {
            log.severe("Nie udało się uruchomić wątku odczytu: " + e);
            closeBeforeReaderStarts(e);
            throw e;
        }

        try {
            connection.send(ProtocolPacket.register(address));
            RegistrationResult result = awaitRegistration();
            if (!result.isSuccess()) {
                throw new IOException("Rejestracja adresu " + address
                        + " odrzucona [" + result.code() + "]: " + result.errorMessage());
            }
            this.address = Address.parse(result.address()).toString();
            Address requested = Address.qualify(address, Address.parse(this.address).domain());
            if (!requested.toString().equals(this.address)) {
                throw new IOException("Demon potwierdził inny adres niż żądany: " + this.address);
            }
            log.info("Zarejestrowano adres klienta " + this.address + " u demona " + daemonAddress);
        } catch (IOException | RuntimeException e) {
            stop(e instanceof IOException io ? io : new IOException("Błąd rejestracji.", e));
            awaitReaderShutdown();
            throw e;
        }
    }

    public String address() {
        return address;
    }

    public SendResult send(Message message) {
        if (message == null || message.recipient() == null || message.recipient().isBlank()) {
            log.warning("Odrzucono wiadomość: brak wiadomości lub adresata.");
            return new SendResult(SendResult.Code.INVALID_MESSAGE,
                    "Wiadomość i adresat nie mogą być puste.");
        }

        IOException failure = termination.get();
        if (failure != null) {
            return new SendResult(SendResult.Code.IO_ERROR, failure.getMessage());
        }

        Message outgoing;
        try {
            Address recipient = Address.qualify(message.recipient(), Address.parse(address).domain());
            outgoing = new Message(address, recipient.toString(), message.payload());
        } catch (IllegalArgumentException e) {
            return new SendResult(SendResult.Code.INVALID_MESSAGE, e.getMessage());
        }
        try {
            connection.send(ProtocolPacket.message(outgoing));
            log.info("Wysłano wiadomość: " + outgoing);
            return new SendResult(SendResult.Code.OK, null);
        } catch (IOException e) {
            log.warning("Nie udało się wysłać wiadomości: " + e);
            stop(e);
            return new SendResult(SendResult.Code.IO_ERROR, e.getMessage());
        }
    }

    public Message receive() throws IOException {
        try {
            return unpack(incoming.take());
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    /** Czeka najwyżej timeoutMillis milisekund; zero oznacza sprawdzenie bez czekania. */
    public Message receive(long timeoutMillis) throws IOException, TimeoutException {
        if (timeoutMillis < 0) {
            throw new IllegalArgumentException("Timeout nie może być ujemny.");
        }

        try {
            Incoming next = incoming.poll(timeoutMillis, TimeUnit.MILLISECONDS);
            if (next == null) {
                throw new TimeoutException("Nie otrzymano wiadomości w ciągu "
                        + timeoutMillis + " ms.");
            }
            return unpack(next);
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    private RegistrationResult awaitRegistration() throws IOException {
        try {
            return registration.get();
        } catch (InterruptedException e) {
            throw interrupted(e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException("Błąd rejestracji.", e.getCause());
        }
    }

    private void readLoop() {
        try {
            while (termination.get() == null) {
                ProtocolPacket packet = connection.readPacket();
                if (packet == null) {
                    throw new EOFException("Demon zamknął połączenie.");
                }

                switch (packet.type()) {
                    case REGISTER_RESULT -> {
                        if (!packet.registrationResult().isSuccess()) {
                            log.warning("Odrzucono rejestrację adresu " + address + ": "
                                    + packet.registrationResult());
                        }
                        if (!registration.complete(packet.registrationResult())) {
                            throw new IOException("Powtórzone potwierdzenie rejestracji.");
                        }
                    }
                    case MESSAGE -> {
                        synchronized (lifecycleLock) {
                            if (termination.get() == null) {
                                incoming.add(new Incoming(packet.message(), null));
                            }
                        }
                        log.info("Odebrano wiadomość z sieci: " + packet.message());
                    }
                    default -> throw new IOException("Nieoczekiwany pakiet od demona: " + packet.type());
                }
            }
        } catch (IOException | RuntimeException e) {
            if (termination.get() == null) {
                log.warning("Zakończono odbieranie: " + e);
            }
            stop(e instanceof IOException io ? io : new IOException("Błąd odbioru.", e));
        } finally {
            stop(new EOFException("Zakończono połączenie z demonem."));
            try {
                connection.close();
            } catch (IOException e) {
                log.fine("Błąd zamykania parsera: " + e);
            }
            log.info("Połączenie zamknięte");
            Logs.close(log);
        }
    }

    private Message unpack(Incoming next) throws IOException {
        if (next.failure() != null) {
            // Znacznik budzi także kolejnych oczekujących na receive().
            incoming.offer(next);
            IOException cause = next.failure();
            if (cause instanceof EOFException) {
                EOFException error = new EOFException(cause.getMessage());
                error.initCause(cause);
                throw error;
            }
            throw new IOException(cause.getMessage(), cause);
        }
        return next.message();
    }

    private void stop(IOException cause) {
        synchronized (lifecycleLock) {
            if (!termination.compareAndSet(null, cause)) {
                return;
            }
            registration.completeExceptionally(cause);
            incoming.offer(new Incoming(null, cause));
        }

        try {
            socket.close();
        } catch (IOException e) {
            cause.addSuppressed(e);
        }
    }

    private void closeBeforeReaderStarts(Throwable cause) {
        try {
            socket.close();
        } catch (IOException e) {
            cause.addSuppressed(e);
        }
        try {
            connection.close();
        } catch (IOException e) {
            cause.addSuppressed(e);
        }
        Logs.close(log);
    }

    private void awaitReaderShutdown() {
        if (Thread.currentThread() == readerThread) {
            return;
        }

        boolean interrupted = false;
        while (readerThread.isAlive()) {
            try {
                readerThread.join();
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static InterruptedIOException interrupted(InterruptedException cause) {
        Thread.currentThread().interrupt();
        InterruptedIOException error = new InterruptedIOException("Przerwano oczekiwanie na wiadomość.");
        error.initCause(cause);
        return error;
    }

    @Override
    public void close() throws IOException {
        stop(new IOException("API klienta zostało zamknięte."));
        synchronized (lifecycleLock) {
            incoming.clear();
            incoming.offer(new Incoming(null, termination.get()));
        }
        awaitReaderShutdown();
    }

    private record Incoming(Message message, IOException failure) {
    }
}
