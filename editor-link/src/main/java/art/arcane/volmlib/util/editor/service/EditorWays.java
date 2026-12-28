package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorIdentity;
import art.arcane.volmlib.util.editor.EditorListener;
import art.arcane.volmlib.util.editor.EditorLog;
import art.arcane.volmlib.util.editor.EditorProduct;
import art.arcane.volmlib.util.editor.ListenerSettings;
import art.arcane.volmlib.util.editor.relay.EditorRelayClient;
import art.arcane.volmlib.util.editor.relay.RelaySettings;
import art.arcane.volmlib.util.editor.transport.EditorRequestHandler;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/** The two ways into the editor. {@link #real} opens a socket and dials the relay; tests give ways that do neither. */
public interface EditorWays {
    /** A bound listener. */
    interface Listener extends AutoCloseable {
        int port();

        /** The listener for the status line, such as {@code listener 127.0.0.1:9799 (http) 1/64 connections}. */
        String describe();

        /** Applies settings that keep the socket. */
        void settings(ListenerSettings next);

        @Override
        void close();
    }

    /** A relay client, connected or trying to. */
    interface Relay extends AutoCloseable {
        boolean isRegistered();

        /** Why the relay cannot be reached, empty while connecting or registered. */
        Optional<String> unreachableReason();

        @Override
        void close();
    }

    Listener listen(ListenerSettings settings, EditorRequestHandler handler) throws IOException;

    Relay dial(RelaySettings settings, EditorIdentity identity, EditorRequestHandler handler);

    /** The embedded listener and the relay client. {@code data} is where relative TLS file names resolve. */
    static EditorWays real(EditorProduct product, Path data, EditorHost host) {
        return new EditorWays() {
            @Override
            public Listener listen(ListenerSettings settings, EditorRequestHandler handler) throws IOException {
                EditorListener listener = new EditorListener(product, settings, data, handler, host::warn);
                try {
                    listener.start();
                } catch (IOException | RuntimeException failure) {
                    listener.close();
                    throw failure;
                }
                return new Listener() {
                    @Override
                    public int port() { return listener.port(); }

                    @Override
                    public String describe() { return listener.describe(); }

                    @Override
                    public void settings(ListenerSettings next) { listener.settings(next); }

                    @Override
                    public void close() { listener.close(); }
                };
            }

            @Override
            public Relay dial(RelaySettings settings, EditorIdentity identity, EditorRequestHandler handler) {
                EditorRelayClient relay = new EditorRelayClient(product, settings, identity, handler, EditorLog.of(host::log, host::warn));
                relay.start();
                return new Relay() {
                    @Override
                    public boolean isRegistered() { return relay.isRegistered(); }

                    @Override
                    public Optional<String> unreachableReason() { return relay.unreachableReason(); }

                    @Override
                    public void close() { relay.close(); }
                };
            }
        };
    }
}
