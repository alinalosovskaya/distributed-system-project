package messaging.daemon;

import messaging.api.MsgApi;
import messaging.api.SendResult;
import messaging.common.Address;
import messaging.common.Config;
import messaging.common.JsonConnection;
import messaging.common.Message;
import messaging.common.Peer;
import messaging.common.ProtocolPacket;
import messaging.common.RegistrationResult;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.Assert.*;

public class RoutingTest {
    private static final Peer B = new Peer("127.0.0.1", 6002);
    private static final Peer A = new Peer("127.0.0.1", 6001);
    private static final Logger LOG = Logger.getAnonymousLogger();
    static {
        LOG.setLevel(Level.OFF);
        LOG.setUseParentHandlers(false);
    }

    @Rule
    public TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void configurationSeparatesDomainsFromNextHopEndpoints() throws Exception {
        Path file = writeConfig("domain=Dom1\npeerPort=6001\n"
                + "route.dom2=localhost:6002\nroute.dom3=localhost:6002\n");
        DaemonConfig config = DaemonConfig.load(file);
        assertEquals("dom1", config.domain());
        assertEquals(6001, config.peerPort());
        assertEquals(new Peer("localhost", 6002), config.routes().get("dom3"));
        MessageRouter router = new MessageRouter(config, LOG);
        assertEquals(1, router.outboxes().size());
        // Konfiguracja klienta nadal nie wymaga domeny ani tablicy routingu.
        assertEquals(5000, Config.load(writeConfig("")).port());
    }

    @Test
    public void invalidConfigurationsFailBeforeStartingDaemon() throws Exception {
        for (String invalid : List.of(
                "peerPort=6001\n",
                "domain=dom1\npeerPort=5000\n",
                "domain=dom1\npeerPort=70000\n",
                "domain=dom1\npeerPort=6001\nroute.DOM1=localhost:6002\n",
                "domain=dom1\npeerPort=6001\nroute.dom2=localhost:70000\n",
                "domain=dom1\npeerPort=6001\nroute.dom2=localhost:not-a-port\n",
                "domain=dom1\npeerPort=6001\nroute.dom2=localhost\n",
                "domain=dom1\npeerPort=6001\nroute.Dom2=localhost:6002\nroute.dom2=localhost:6003\n",
                "domain=dom1\npeerPort=6001\npeers=localhost:6002\n")) {
            Path file = writeConfig(invalid);
            assertThrows("Nie odrzucono: " + invalid, IOException.class, () -> DaemonConfig.load(file));
        }
    }

    @Test(timeout = 10000)
    public void staticAndDynamicRegistrationReturnFullAddressesAndRejectForeignDomains() throws Exception {
        try (MiniDaemon daemon = daemon("dom1", Map.of());
             MsgApi dynamic = new MsgApi(daemon.clientConfig());
             MsgApi alice = new MsgApi(daemon.clientConfig(), "alice")) {
            assertEquals("dom1", Address.parse(dynamic.address()).domain());
            java.util.UUID.fromString(Address.parse(dynamic.address()).local());
            assertEquals("alice@dom1", alice.address());
            assertThrows(IOException.class, () -> new MsgApi(daemon.clientConfig(), "alice@DOM1"));
            assertThrows(IOException.class, () -> new MsgApi(daemon.clientConfig(), "bob@dom2"));
            try (MsgApi full = new MsgApi(daemon.clientConfig(), "bob@DOM1")) {
                assertEquals("bob@dom1", full.address());
            }
        }
    }

    @Test(timeout = 10000)
    public void localDeliveryKeepsJsonPayloadAndSupportsShortRecipientAliases() throws Exception {
        try (MiniDaemon daemon = daemon("dom1", Map.of());
             MsgApi alice = new MsgApi(daemon.clientConfig(), "alice");
             MsgApi bob = new MsgApi(daemon.clientConfig(), "bob")) {
            String payload = "Cudzysłów \" i ukośnik \\\nNowa linia: ąćęłńóśźż";
            assertTrue(alice.send(Message.to("bob", payload)).isSuccess());
            assertEquals(new Message("alice@dom1", "bob@dom1", payload), bob.receive(2000));
            assertEquals(SendResult.Code.INVALID_MESSAGE,
                    alice.send(Message.to("bob@@dom2", "Błąd")).code());
            assertThrows(TimeoutException.class, () -> bob.receive(20));
            assertTrue(bob.send(Message.to(alice.address(), "Po timeout" )).isSuccess());
            assertEquals("Po timeout", alice.receive(2000).payload());
        }
    }

    @Test(timeout = 10000)
    public void unregisteredLocalRecipientStillGetsBufferedMessagesInOrder() throws Exception {
        try (MiniDaemon daemon = daemon("dom1", Map.of());
             MsgApi alice = new MsgApi(daemon.clientConfig(), "alice")) {
            for (int i = 0; i < 10; i++) {
                assertTrue(alice.send(Message.to("later@dom1", "Wiadomość " + i)).isSuccess());
            }
            try (MsgApi later = new MsgApi(daemon.clientConfig(), "later")) {
                for (int i = 0; i < 10; i++) {
                    assertEquals(new Message("alice@dom1", "later@dom1", "Wiadomość " + i),
                            later.receive(2000));
                }
            }
        }
    }

    @Test
    public void unknownDomainsAndInvalidAddressesAreNotAddedToAnyQueue() {
        MessageRouter router = router("dom1", Map.of("dom2", B));
        assertEquals(MessageRouter.Result.UNKNOWN_DOMAIN,
                router.route(new Message("alice@dom1", "bob@unknown", "Drop")));
        assertEquals(MessageRouter.Result.INVALID_MESSAGE,
                router.route(new Message("alice@dom1", "bob@@dom2", "Drop")));
        assertEquals(MessageRouter.Result.INVALID_MESSAGE,
                router.route(new Message("alice", "bob@dom2", "Drop")));
        assertEquals(0, router.outboxes().get(B).pendingCount());
        assertTrue(router.clients().register("bob@dom1").isEmpty());
    }

    @Test(timeout = 10000)
    public void offlinePeerBufferSurvivesFailedWriteAndFlushesBeforeNewMessages() throws Exception {
        MessageRouter router = router("dom1", Map.of("dom2", B, "dom3", B));
        Message first = new Message("alice@dom1", "bob@dom2", "Pierwsza");
        Message second = new Message("alice@dom1", "carol@dom3", "Druga");
        assertEquals(MessageRouter.Result.REMOTE_QUEUED, router.route(first));
        router.route(second);
        PeerOutbox outbox = router.outboxes().get(B);
        assertEquals(2, outbox.pendingCount());
        assertThrows(IOException.class, () -> outbox.forwardNext(message -> {
            throw new IOException("Symulacja zerwanego połączenia");
        }));
        assertEquals(2, outbox.pendingCount());
        Message third = new Message("alice@dom1", "bob@dom2", "Trzecia");
        router.route(third);
        List<Message> sent = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            outbox.forwardNext(sent::add);
        }
        assertEquals(List.of(first, second, third), sent);
        assertEquals(0, outbox.pendingCount());
    }

    @Test(timeout = 10000)
    public void connectedTransportWaitsForMessagesAndContinuesAfterAnIdlePeriod() throws Exception {
        MessageRouter router = router("dom1", Map.of("dom2", B));
        PeerOutbox outbox = router.outboxes().get(B);
        ExecutorService workers = Executors.newSingleThreadExecutor();
        try {
            java.util.concurrent.BlockingQueue<Message> delivered = new java.util.concurrent.LinkedBlockingQueue<>();
            Future<?> writer = workers.submit(() -> {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        outbox.forwardNext(delivered::add);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException e) {
                    throw new AssertionError(e);
                }
            });
            for (int i = 0; i < 2; i++) {
                Message message = new Message("alice@dom1", "bob@dom2", "Wiadomość " + i);
                router.route(message);
                assertEquals(message, delivered.poll(2, TimeUnit.SECONDS));
            }
            writer.cancel(true);
        } finally {
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(2, TimeUnit.SECONDS));
        }
    }

    @Test(timeout = 15000)
    public void multihopDeliveryAndRepliesPreserveOriginalSenderAndRecipient() throws Exception {
        Peer c = new Peer("127.0.0.1", 6003);
        try (MiniDaemon a = daemon("dom1", Map.of("dom3", B));
             MiniDaemon b = daemon("dom2", Map.of("dom1", A, "dom3", c));
             MiniDaemon last = daemon("dom3", Map.of("dom1", B));
             MsgApi alice = new MsgApi(a.clientConfig(), "alice");
             MsgApi carol = new MsgApi(last.clientConfig(), "carol")) {
            assertTrue(alice.send(Message.to(carol.address(), "Przez dom2")).isSuccess());
            // Połączenia między demonami są zastąpione transportem pamięciowym.
            // Prawdziwe połączenia TCP klient-demon działają w tym teście normalnie.
            a.router.outboxes().get(B).forwardNext(message -> b.router.route(message));
            b.router.outboxes().get(c).forwardNext(message -> last.router.route(message));
            assertEquals(new Message(alice.address(), carol.address(), "Przez dom2"), carol.receive(2000));
            assertTrue(carol.send(Message.to(alice.address(), "Odpowiedź")).isSuccess());
            last.router.outboxes().get(B).forwardNext(message -> b.router.route(message));
            b.router.outboxes().get(A).forwardNext(message -> a.router.route(message));
            assertEquals(new Message(carol.address(), alice.address(), "Odpowiedź"), alice.receive(2000));
        }
    }

    @Test(timeout = 10000)
    public void rawClientCannotSpoofSenderAndReceivesQualifiedRegistrationAddress() throws Exception {
        try (MiniDaemon daemon = daemon("dom1", Map.of());
             MsgApi bob = new MsgApi(daemon.clientConfig(), "bob");
             Socket socket = new Socket("127.0.0.1", daemon.listener.getLocalPort());
             JsonConnection connection = new JsonConnection(socket)) {
            socket.setSoTimeout(2000);
            connection.send(ProtocolPacket.register("alice"));
            RegistrationResult result = connection.readPacket().registrationResult();
            assertTrue(result.isSuccess());
            assertEquals("alice@dom1", result.address());
            connection.send(ProtocolPacket.message(new Message("impostor@dom2", "bob", "Test")));
            assertEquals(new Message("alice@dom1", "bob@dom1", "Test"), bob.receive(2000));
        }
    }

    @Test(timeout = 15000)
    public void concurrentSendersKeepPerSenderFifoInSharedPeerOutbox() throws Exception {
        MessageRouter router = router("dom1", Map.of("dom2", B));
        ExecutorService producers = Executors.newFixedThreadPool(4);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> tasks = new ArrayList<>();
            for (int sender = 0; sender < 4; sender++) {
                final int id = sender;
                tasks.add(producers.submit(() -> {
                    start.await();
                    for (int index = 0; index < 50; index++) {
                        router.route(new Message("client" + id + "@dom1", "bob@dom2", Integer.toString(index)));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> task : tasks) {
                task.get(5, TimeUnit.SECONDS);
            }
            int[] next = new int[4];
            PeerOutbox outbox = router.outboxes().get(B);
            assertEquals(200, outbox.pendingCount());
            for (int i = 0; i < 200; i++) {
                outbox.forwardNext(message -> {
                    int id = Integer.parseInt(Address.parse(message.sender()).local().substring(6));
                    assertEquals(Integer.toString(next[id]++), message.payload());
                });
            }
            assertArrayEquals(new int[]{50, 50, 50, 50}, next);
        } finally {
            producers.shutdownNow();
        }
    }

    private Path writeConfig(String routing) throws IOException {
        Path path = temporary.newFile().toPath();
        Files.writeString(path, "host=127.0.0.1\nport=5000\nlogDir="
                + temporary.getRoot().toPath().toString().replace("\\", "/") + "\n" + routing,
                StandardCharsets.UTF_8);
        return path;
    }

    private MessageRouter router(String domain, Map<String, Peer> routes) {
        Config config = new Config("127.0.0.1", 5000, temporary.getRoot().toPath(), List.of());
        return new MessageRouter(new DaemonConfig(config, domain, 6000, routes), LOG);
    }

    private MiniDaemon daemon(String domain, Map<String, Peer> routes) throws IOException {
        return new MiniDaemon(domain, routes, temporary.getRoot().toPath());
    }

    private static final class MiniDaemon implements AutoCloseable {
        private final ServerSocket listener;
        private final Config clientConfig;
        private final MessageRouter router;
        private final Thread acceptor;
        private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
        private final List<Thread> handlers = new java.util.concurrent.CopyOnWriteArrayList<>();

        MiniDaemon(String domain, Map<String, Peer> routes, Path logs) throws IOException {
            listener = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            clientConfig = new Config("127.0.0.1", listener.getLocalPort(), logs, List.of());
            int peerPort = listener.getLocalPort() == 6000 ? 6001 : 6000;
            router = new MessageRouter(new DaemonConfig(clientConfig, domain, peerPort, routes), LOG);
            acceptor = new Thread(() -> {
                while (!listener.isClosed()) {
                    try {
                        Socket socket = listener.accept();
                        sockets.add(socket);
                        Thread handler = new Thread(() -> {
                            try {
                                ClientHandler.handle(socket, router, LOG);
                            } finally {
                                sockets.remove(socket);
                            }
                        });
                        handlers.add(handler);
                        handler.start();
                    } catch (IOException e) {
                        if (!listener.isClosed()) {
                            throw new AssertionError(e);
                        }
                    }
                }
            });
            acceptor.start();
        }

        Config clientConfig() {
            return clientConfig;
        }

        @Override
        public void close() throws Exception {
            listener.close();
            acceptor.join(2000);
            for (Socket socket : sockets) {
                socket.close();
            }
            for (Thread handler : handlers) {
                handler.join(2000);
                assertFalse("Wątek klienta nie zakończył pracy", handler.isAlive());
            }
            assertFalse("Wątek accept nie zakończył pracy", acceptor.isAlive());
        }
    }
}
