"""Serve precisely framed test responses on the internal Docker network."""
import socketserver
import ssl
import sys
import time
from pathlib import Path

CERTIFICATES = Path("/fixture/rotation/9443")
COORDINATION = Path("/diagnostic")
PAYLOAD = b"0123456789abcdef" * 1024
OUTCOME = sys.argv[1]


def chunk(payload):
    return f"{len(payload):x}\r\n".encode("ascii") + payload + b"\r\n"


class Response(socketserver.StreamRequestHandler):
    def setup(self):
        self.request.settimeout(5)
        # Read the symlink for each handshake. An accepted connection retains its original certificate.
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        certificates = CERTIFICATES.resolve(strict=True)
        context.load_cert_chain(certificates / "server.pem", certificates / "server.key")
        self.request = context.wrap_socket(self.request, server_side=True)
        super().setup()

    def handle(self):
        request = self.rfile.readline(4096)
        authenticated = False
        while (header := self.rfile.readline(4096)) not in (b"", b"\r\n"):
            authenticated |= header.lower().startswith(b"authorization:") and (
                header.partition(b":")[2].strip() == b"Bearer central-consumer-test"
            )
        if not authenticated:
            self.wfile.write(b"HTTP/1.1 401 Unauthorized\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
            return
        if request.startswith(b"POST /api/v0/version "):
            self.wfile.write(
                b"HTTP/1.1 200 OK\r\nContent-Length: 17\r\nConnection: close\r\n\r\n"
                b'{"Version":"0.0"}'
            )
            return
        if not request.startswith(b"POST /api/v0/cat?"):
            raise ValueError(f"Unexpected request line {request!r}")

        midpoint = len(PAYLOAD) // 2
        self.wfile.write(
            b"HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n"
            b"Trailer: X-Stream-Error\r\n" + f"X-Content-Length: {len(PAYLOAD)}\r\n\r\n".encode("ascii")
            + chunk(PAYLOAD[:midpoint])
        )
        deadline = time.monotonic() + 35
        while not (COORDINATION / "release-tail").exists():
            if time.monotonic() >= deadline:
                raise TimeoutError("Controller never released the response tail")
            time.sleep(0.025)

        if OUTCOME != "short-body":
            self.wfile.write(chunk(PAYLOAD[midpoint:]))
        if OUTCOME == "error-trailer":
            self.wfile.write(b"0\r\nX-Stream-Error: fixture late failure\r\n\r\n")
        elif OUTCOME != "missing-end":
            self.wfile.write(b"0\r\n\r\n")
        self.request.settimeout(1)
        try:
            self.request.unwrap().close()
        except (OSError, ValueError):
            # The peer can close first after reading a valid end or rejecting the partial response.
            self.request.close()
        (COORDINATION / "wire-closed").touch()
        sent = midpoint if OUTCOME == "short-body" else len(PAYLOAD)
        print(f"wire={OUTCOME} payload_bytes={sent} terminal_chunk={OUTCOME != 'missing-end'}", flush=True)


class Server(socketserver.ThreadingTCPServer):
    daemon_threads = True

    def handle_error(self, request, client_address):
        # During rotation, the client deliberately rejects one readiness handshake.
        if not isinstance(sys.exc_info()[1], ssl.SSLError):
            super().handle_error(request, client_address)


with Server(("0.0.0.0", 9443), Response) as server:
    (COORDINATION / "listening").touch()
    server.serve_forever()
