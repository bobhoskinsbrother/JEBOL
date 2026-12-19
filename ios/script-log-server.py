import json
import subprocess
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PATIENCE_SECONDS = 60

device = sys.argv[1]

printed = []
arrived = threading.Condition()


def follow_the_log():
    streaming = subprocess.Popen(
        ["xcrun", "simctl", "spawn", device, "log", "stream", "--style", "ndjson", "--level", "info",
         "--predicate", 'category == "script"'],
        stdout=subprocess.PIPE, text=True)
    for line in streaming.stdout:
        try:
            entry = json.loads(line)
        except ValueError:
            continue
        if "subsystem" not in entry or "eventMessage" not in entry:
            continue
        with arrived:
            printed.append((entry["subsystem"], entry["eventMessage"]))
            arrived.notify_all()


def first_line(app, starting, start_index):
    def found():
        for index in range(start_index, len(printed)):
            subsystem, message = printed[index]
            if subsystem == app and message.startswith(starting):
                return index, message
        return None

    with arrived:
        arrived.wait_for(lambda: found() is not None, timeout=PATIENCE_SECONDS)
        return found()


class Answers(BaseHTTPRequestHandler):
    def do_GET(self):
        asked = urlparse(self.path)
        given = {name: values[0] for name, values in parse_qs(asked.query).items()}
        if asked.path == "/line":
            line = first_line(given["app"], given.get("starting", ""), int(given.get("from", "0")))
            if line is None:
                self.answer(404, "no line from %s starting %r within %d seconds; it printed %r" % (
                    given["app"], given.get("starting", ""), PATIENCE_SECONDS,
                    [message for subsystem, message in printed if subsystem == given["app"]]))
            else:
                self.answer(200, "%d\t%s" % line)
        elif asked.path == "/count":
            with arrived:
                self.answer(200, str(len(printed)))
        elif asked.path == "/appinfo":
            described = subprocess.run(["xcrun", "simctl", "appinfo", device, given["app"]],
                                       capture_output=True, text=True)
            self.answer(200, described.stdout + described.stderr)
        else:
            self.answer(404, "asked for " + asked.path)

    def answer(self, status, text):
        body = text.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, format, *args):
        pass


threading.Thread(target=follow_the_log, daemon=True).start()
server = ThreadingHTTPServer(("127.0.0.1", 0), Answers)
print(server.server_address[1], flush=True)
server.serve_forever()
