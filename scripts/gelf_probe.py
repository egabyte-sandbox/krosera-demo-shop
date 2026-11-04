"""Runs the shop jar for a while and collects what it sends to a local GELF/TCP port (null-byte framed, like the Graylog input).

Stand-in for Graylog when no Graylog is available. Usage:
  python -I -X utf8 scripts/gelf_probe.py <jar> <seconds> [ENV=VALUE ...]
Prints a summary of the received GELF records (levels, exception types, version/commit fields).
"""
import collections
import json
import os
import re
import socket
import subprocess
import sys
import time

jar, seconds = sys.argv[1], int(sys.argv[2])
env = dict(os.environ)
env.update(a.split("=", 1) for a in sys.argv[3:])
env.setdefault("SPRING_PROFILES_ACTIVE", "gelf")
env.setdefault("GELF_HOST", "127.0.0.1")
env.setdefault("GELF_PORT", "12201")

server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
server.bind(("127.0.0.1", int(env["GELF_PORT"])))
server.listen(4)
server.settimeout(0.5)

proc = subprocess.Popen(["java", "-Xmx256m", "-jar", jar], env=env, stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL)
records = []
buffers = {}
deadline = time.time() + seconds
conns = []
try:
    while time.time() < deadline:
        try:
            conn, _ = server.accept()
            conn.settimeout(0.05)
            conns.append(conn)
            buffers[conn] = b""
        except socket.timeout:
            pass
        for conn in list(conns):
            try:
                chunk = conn.recv(65536)
            except socket.timeout:
                continue
            except OSError:
                conns.remove(conn)
                continue
            if not chunk:
                conns.remove(conn)
                continue
            buffers[conn] += chunk
            *frames, buffers[conn] = buffers[conn].split(bytes([0]))
            records.extend(json.loads(f) for f in frames if f)
finally:
    proc.terminate()
    try:
        proc.wait(10)
    except subprocess.TimeoutExpired:
        proc.kill()

levels = collections.Counter(r.get("_level_name", r.get("level")) for r in records)
errors = collections.Counter()
for r in records:
    if r.get("_level_name") == "ERROR":
        match = re.search(r"([\w.]+(?:Exception|Error))", r.get("full_message", ""))
        errors[match.group(1) if match else "?"] += 1
sample = next((r for r in records if r.get("_level_name") == "ERROR"), records[0] if records else {})
print("records:", len(records))
print("levels:", dict(levels))
print("error types:", dict(errors))
print("fields:", sorted(k for k in sample if k.startswith("_")))
print("version/commit:", sample.get("_version"), sample.get("_commit"), "service:", sample.get("_service"))
print("sample short_message:", sample.get("short_message"))
print("sample full_message head:", (sample.get("full_message") or "")[:160].replace("\n", " | "))
