#!/usr/bin/env python3
"""Cổng ra mạng cho máy ảo, chậm và hay đứt theo ý: mang-cham.py <cổng> <file điều khiển>
File điều khiển có một dòng "<KB mỗi giây, 0 là hết cỡ> <cứ chừng này KB thì cắt, 0 là không cắt>", đổi lúc nào cũng được.
Máy ảo đi qua đây bằng: settings put global http_proxy 10.0.2.2:<cổng>
(Lệnh "network speed" của máy ảo không dùng được: trên máy GitHub nó làm mạng đứng hẳn.)"""
import os
import socket
import sys
import threading
import time
from urllib.parse import urlsplit

CONTROL = sys.argv[2]
UP = urlsplit(os.environ.get("HTTPS_PROXY") or os.environ.get("https_proxy") or "")


def setting():
    try:
        with open(CONTROL) as f:
            speed, cut = f.read().split()
            return int(speed) * 1024, int(cut) * 1024
    except (OSError, ValueError):  # đang ghi dở
        return 0, 0


def head(s):
    data = b""
    while b"\r\n\r\n" not in data:
        more = s.recv(4096)
        if not more:
            raise OSError("đứt lúc chưa hỏi xong")
        data += more
    return data


def close(*sockets):
    for s in sockets:
        try:
            s.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass


def pump(source, target, slow):
    sent = 0
    try:
        while True:
            data = source.recv(16384)
            if not data:
                break
            target.sendall(data)
            if slow:
                sent += len(data)
                speed, cut = setting()
                if speed:
                    time.sleep(len(data) / speed)
                if cut and sent >= cut:
                    break
    except OSError:
        pass
    close(source, target)


def serve(client):
    server = None
    try:
        asked = head(client)
        method, where, _ = asked.split(b"\r\n", 1)[0].decode().split(" ")
        tunnel = method == "CONNECT"
        host = where if tunnel else urlsplit(where).netloc
        name, _, port = host.partition(":")
        server = socket.create_connection((UP.hostname, UP.port) if UP.hostname else (name, int(port or 80)), 20)
        server.settimeout(None)
        if UP.hostname or not tunnel:
            server.sendall(asked)
        else:
            client.sendall(b"HTTP/1.1 200 OK\r\n\r\n")
        threading.Thread(target=pump, args=(client, server, False), daemon=True).start()
        pump(server, client, True)
    except (OSError, ValueError):
        close(client)
    finally:
        client.close()
        if server:
            server.close()


listener = socket.create_server(("127.0.0.1", int(sys.argv[1])), backlog=50)
print("cổng mạng chậm đã mở", flush=True)
while True:
    threading.Thread(target=serve, args=(listener.accept()[0],), daemon=True).start()
