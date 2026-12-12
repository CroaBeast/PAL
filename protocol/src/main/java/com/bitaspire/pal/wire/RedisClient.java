package com.bitaspire.pal.wire;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The little RESP client the bridge runs on, for the backend and the proxy alike.
 *
 * <p>PAL does not ship Jedis or Lettuce: the bridge speaks four commands plus a
 * subscription, and a dependency that size is not worth shading into every platform jar.
 *
 * <p>Each command opens its own connection and closes it. That is deliberate: bridge
 * traffic is a handful of messages per login, and a pooled connection shared across the
 * server threads would cost more to get right than it saves.
 */
public final class RedisClient {

    private final RedisSettings settings;
    private final int timeoutMillis;

    public RedisClient(@NotNull String uri) {
        this.settings = RedisSettings.from(uri);
        this.timeoutMillis = 2000;
    }

    @Nullable
    public String get(@NotNull String key) throws IOException {
        Object result = command("GET", key);
        return result instanceof String ? (String) result : null;
    }

    public void set(@NotNull String key, @NotNull String value, long ttlMillis) throws IOException {
        if (ttlMillis > 0L) command("SET", key, value, "PX", String.valueOf(ttlMillis));
        else command("SET", key, value);
    }

    public void del(@NotNull String key) throws IOException {
        command("DEL", key);
    }

    public void publish(@NotNull String channel, @NotNull String message) throws IOException {
        command("PUBLISH", channel, message);
    }

    /** Blocks the calling thread until the flag closes, reconnecting after a dropped socket. */
    public void subscribe(@NotNull String channel, @NotNull Consumer<String> consumer, @NotNull CloseFlag closeFlag) {
        while (!closeFlag.isClosed()) {
            try (Connection connection = open()) {
                connection.write(commandBytes("SUBSCRIBE", channel));

                while (!closeFlag.isClosed()) {
                    Object item = connection.read();
                    if (!(item instanceof List)) continue;

                    List<?> values = (List<?>) item;
                    if (values.size() < 3 || !"message".equalsIgnoreCase(String.valueOf(values.get(0)))) continue;
                    consumer.accept(String.valueOf(values.get(2)));
                }
            } catch (IOException ignored) {
                sleep();
            }
        }
    }

    @Nullable
    private Object command(@NotNull String... parts) throws IOException {
        try (Connection connection = open()) {
            connection.write(commandBytes(parts));
            return connection.read();
        }
    }

    @NotNull
    private Connection open() throws IOException {
        Connection connection = new Connection(settings.getHost(), settings.getPort(), timeoutMillis);

        if (settings.getPassword() != null && !settings.getPassword().trim().isEmpty()) {
            connection.write(commandBytes("AUTH", settings.getPassword()));
            connection.read();
        }

        if (settings.getDatabase() > 0) {
            connection.write(commandBytes("SELECT", String.valueOf(settings.getDatabase())));
            connection.read();
        }

        return connection;
    }

    private byte[] commandBytes(@NotNull String... parts) {
        StringBuilder builder = new StringBuilder();
        builder.append('*').append(parts.length).append("\r\n");

        for (String part : parts) {
            byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
            builder.append('$').append(bytes.length).append("\r\n").append(part).append("\r\n");
        }

        return builder.toString().getBytes(StandardCharsets.UTF_8);
    }

    private void sleep() {
        try {
            Thread.sleep(1000L);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /** Lets a caller stop {@link #subscribe} without interrupting the thread. */
    public interface CloseFlag {
        boolean isClosed();
    }

    private static final class Connection implements Closeable {

        private final Socket socket;
        private final BufferedInputStream input;
        private final BufferedOutputStream output;

        private Connection(@NotNull String host, int port, int timeoutMillis) throws IOException {
            socket = new Socket(host, port);
            socket.setSoTimeout(timeoutMillis);
            input = new BufferedInputStream(socket.getInputStream());
            output = new BufferedOutputStream(socket.getOutputStream());
        }

        private void write(byte[] bytes) throws IOException {
            output.write(bytes);
            output.flush();
        }

        @Nullable
        private Object read() throws IOException {
            int type = input.read();
            if (type < 0) return null;

            switch (type) {
                case '+':
                    return line();
                case '-':
                    throw new IOException(line());
                case ':':
                    return Long.parseLong(line());
                case '$':
                    return bulk();
                case '*':
                    return array();
                default:
                    throw new IOException("Invalid Redis response type: " + (char) type);
            }
        }

        @Nullable
        private String bulk() throws IOException {
            int length = Integer.parseInt(line());
            if (length < 0) return null;

            byte[] bytes = new byte[length];
            int offset = 0;
            while (offset < length) {
                int read = input.read(bytes, offset, length - offset);
                if (read < 0) throw new IOException("Unexpected Redis EOF");
                offset += read;
            }

            input.read();
            input.read();
            return new String(bytes, StandardCharsets.UTF_8);
        }

        @NotNull
        private List<Object> array() throws IOException {
            int length = Integer.parseInt(line());
            List<Object> result = new ArrayList<>(Math.max(0, length));
            for (int index = 0; index < length; index++) result.add(read());
            return result;
        }

        @NotNull
        private String line() throws IOException {
            StringBuilder builder = new StringBuilder();
            int previous = -1;
            int current;

            while ((current = input.read()) >= 0) {
                if (previous == '\r' && current == '\n') {
                    builder.setLength(builder.length() - 1);
                    break;
                }

                builder.append((char) current);
                previous = current;
            }

            return builder.toString();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
