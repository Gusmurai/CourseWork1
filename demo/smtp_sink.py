"""Local verification sink. Accepts only loopback connections and never relays mail."""
import argparse
from email import policy
from email.parser import BytesParser
from pathlib import Path
import socketserver


class MailHandler(socketserver.StreamRequestHandler):
    def reply(self, text):
        self.wfile.write(text.encode("ascii") + b"\r\n")

    def handle(self):
        self.reply("220 local verification SMTP")
        while line := self.rfile.readline():
            command = line.split(maxsplit=1)[0].upper() if line.strip() else b""
            if command in (b"EHLO", b"HELO", b"MAIL", b"RCPT", b"RSET", b"NOOP"):
                self.reply("250 OK")
            elif command == b"QUIT":
                self.reply("221 Bye")
                return
            elif command == b"DATA":
                self.read_message()
            else:
                self.reply("500 Unsupported command")

    def read_message(self):
        self.reply("354 End data with <CRLF>.<CRLF>")
        lines = []
        while line := self.rfile.readline():
            if line == b".\r\n":
                break
            lines.append(line[1:] if line.startswith(b"..") else line)
        if not line:
            return

        if self.server.fail_once:
            self.server.fail_once = False
            self.reply("451 Temporary test failure")
            return

        data = b"".join(lines)
        message = BytesParser(policy=policy.default).parsebytes(data)
        assert message["To"] and message["Subject"]
        self.server.captures += 1
        (self.server.output / f"{self.server.captures:03}.eml").write_bytes(data)
        self.reply("250 Captured")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=1025)
    parser.add_argument("--output", type=Path, default=Path("target/api-verification/mail"))
    parser.add_argument("--fail-once", action="store_true")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    with socketserver.TCPServer(("127.0.0.1", args.port), MailHandler) as server:
        server.fail_once = args.fail_once
        server.output = args.output
        server.captures = 0
        server.serve_forever()


if __name__ == "__main__":
    main()

