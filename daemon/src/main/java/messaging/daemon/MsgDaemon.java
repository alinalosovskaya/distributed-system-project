package messaging.daemon;

import messaging.common.Config;
import messaging.common.Logs;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.logging.Logger;

public class MsgDaemon {
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.err.println("Użycie: MsgDaemon <plik konfiguracyjny>");
            System.exit(1);
        }

        DaemonConfig daemonConfig = DaemonConfig.load(Path.of(args[0]));
        Config config = daemonConfig.connection();

        Logger log = Logs.create(config.logDir().resolve("daemon-" + config.port() + ".log"), true);
        MessageRouter router = new MessageRouter(daemonConfig, log);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Demon kończy działanie.");
            Logs.close(log);
        }));

        try (ServerSocket serverSocket = new ServerSocket(config.port(), 50, InetAddress.getByName(config.host()))) {

            log.info("Demon wystartował, nasłuchuje na " + config.host() + ":" + config.port());

            log.info("Domena demona: " + daemonConfig.domain());
            log.info("Port peerów przygotowany w konfiguracji: " + daemonConfig.peerPort()
                    + " (obsługa połączeń zostanie dodana w zadaniu 24)");
            if (daemonConfig.routes().isEmpty()) {
                log.info("Brak skonfigurowanych tras");
            } else {
                log.info("Tablica routingu: " + daemonConfig.routes());
            }

            while (true) {
                Socket socket = serverSocket.accept();
                new Thread(() -> ClientHandler.handle(socket, router, log)).start();
            }
        } catch (IOException e) {
            log.severe("Demon przestał działać na " + config.host() + ":" + config.port() + ": " + e.getMessage());
            System.exit(1);
        }
    }
}
