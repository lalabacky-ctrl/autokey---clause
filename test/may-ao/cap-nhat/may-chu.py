"""GitHub giả để thử tự cập nhật: phát <thư mục>/www qua https ở cổng 8443.

File <thư mục>/kieu ghi các trục trặc muốn giả: "a-hong" (chỗ hỏi đầu không trả lời được), "hong" (cả hai chỗ),
"dut" (cứ 3 MB lại đứt), "cham" (tải mất chừng 15 giây). Chỗ hỏi đầu cho tải tiếp khúc còn thiếu, chỗ sau thì không, như thật.
"""
import http.server
import pathlib
import ssl
import sys
import time

GOC = pathlib.Path(sys.argv[1])


class TraLoi(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        kieu = (GOC / "kieu").read_text().split()
        file = GOC / "www" / self.path.lstrip("/")
        khuc = self.headers["Range"] if self.path.startswith("/a/") else None
        print(self.path, self.headers["User-Agent"], self.headers["Accept"], khuc, flush=True)
        if "hong" in kieu or ("a-hong" in kieu and self.path.startswith("/a/")) or not file.is_file():
            self.send_error(404)
            return
        data = file.read_bytes()
        if khuc:
            tu = int(khuc.removeprefix("bytes=").rstrip("-"))
            self.send_response(206)
            self.send_header("Content-Range", f"bytes {tu}-{len(data) - 1}/{len(data)}")
            data = data[tu:]
        else:
            self.send_response(200)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        if not self.path.endswith(".apk"):
            kieu = []
        if "dut" in kieu:
            data = data[:3_000_000]
        step = len(data) // 30 + 1 if "cham" in kieu else len(data)
        for i in range(0, len(data), step):
            self.wfile.write(data[i:i + step])
            time.sleep(0.5 if "cham" in kieu else 0)

    def log_message(self, *args):
        pass


server = http.server.ThreadingHTTPServer(("127.0.0.1", 8443), TraLoi)
context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
context.load_cert_chain(GOC / "ca/may-chu.pem", GOC / "ca/may-chu.key")
server.socket = context.wrap_socket(server.socket, server_side=True)
server.serve_forever()
