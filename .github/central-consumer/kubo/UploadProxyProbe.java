package org.acme;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/** Forwards TLS bytes unchanged and observes the client-facing TCP connection. */
final class UploadProxyProbe implements AutoCloseable {
    private final ServerSocket listener;
    private final java.util.concurrent.ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final ConcurrentHashMap<Integer, Link> links = new ConcurrentHashMap<>();
    private final String proxy;

    UploadProxyProbe(String proxy) throws IOException {
        this.proxy = proxy;
        listener = new ServerSocket(19081, 8, InetAddress.getByName("127.0.0.1"));
        workers.execute(this::accept);
    }

    CompletableFuture<Void> clientClosed(int nginxRemotePort) {
        return links.get(nginxRemotePort).clientClosed;
    }

    private void accept() {
        while (!listener.isClosed()) {
            try {
                var client = listener.accept();
                try {
                    var nginx = new Socket(proxy, 8443);
                    var link = new Link(client, nginx);
                    links.put(nginx.getLocalPort(), link);
                    workers.execute(link::forwardClient);
                    workers.execute(link::forwardNginx);
                } catch (IOException failure) {
                    client.close();
                    throw failure;
                }
            } catch (IOException failure) {
                if (!listener.isClosed()) {
                    throw new java.io.UncheckedIOException(failure);
                }
            }
        }
    }

    @Override
    public void close() throws IOException {
        listener.close();
        workers.shutdown();
        for (var link : links.values()) {
            link.client.close();
            link.nginx.close();
        }
        workers.close();
    }

    private record Link(Socket client, Socket nginx, CompletableFuture<Void> clientClosed) {
        Link(Socket client, Socket nginx) {
            this(client, nginx, new CompletableFuture<>());
        }

        void forwardClient() {
            try (var input = client.getInputStream()) {
                var output = nginx.getOutputStream();
                byte[] buffer = new byte[8192];
                boolean writable = true;
                for (int n; (n = input.read(buffer)) != -1;) {
                    if (writable) {
                        try {
                            output.write(buffer, 0, n);
                        } catch (IOException upstreamClosed) {
                            // The upstream socket says nothing about the client-facing socket.
                            writable = false;
                        }
                    }
                }
                clientClosed.complete(null);
            } catch (IOException clientReset) {
                clientClosed.complete(null);
            } finally {
                shutdownOutput(nginx);
            }
        }

        void forwardNginx() {
            try {
                nginx.getInputStream().transferTo(client.getOutputStream());
            } catch (IOException closed) {
                // The client-facing reader independently observes EOF or reset.
            } finally {
                shutdownOutput(client);
            }
        }

        private static void shutdownOutput(Socket socket) {
            try {
                socket.shutdownOutput();
            } catch (IOException closed) {
                // The connection was already closed.
            }
        }
    }
}
