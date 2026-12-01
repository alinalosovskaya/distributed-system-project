package tcpecho.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

public final class Logs {
    private Logs() {
    }

    public static Logger create(Path file, boolean console)
            throws IOException {
        Path absolute = file.toAbsolutePath();
        Files.createDirectories(absolute.getParent());

        Formatter formatter = new LineFormatter();

        FileHandler fileHandler = new FileHandler(
                absolute.toString().replace('\\', '/'), true);
        fileHandler.setEncoding("UTF-8");
        fileHandler.setFormatter(formatter);

        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(fileHandler);

        if (console) {
            ConsoleHandler consoleHandler = new ConsoleHandler();
            consoleHandler.setFormatter(formatter);
            logger.addHandler(consoleHandler);
        }

        return logger;
    }

    public static void close(Logger logger) {
        for (Handler handler : logger.getHandlers()) {
            logger.removeHandler(handler);
            handler.close();
        }
    }

    private static final class LineFormatter extends Formatter {
        private static final DateTimeFormatter TIME =
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
                        .withZone(ZoneId.systemDefault());

        @Override
        public String format(LogRecord record) {
            String message = formatMessage(record)
                    .replace("\r", "")
                    .replace("\n", "\\n");

            StringBuilder line = new StringBuilder()
                    .append(TIME.format(record.getInstant()))
                    .append(' ')
                    .append(String.format("%-7s", record.getLevel().getName()))
                    .append(' ')
                    .append(message);

            if (record.getThrown() != null) {
                line.append(" | ").append(record.getThrown());
            }

            return line.append(System.lineSeparator()).toString();
        }
    }
}