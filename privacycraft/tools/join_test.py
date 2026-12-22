#!/usr/bin/env python3
"""Полный тест входа на сервер как клиент 1.21.1: login -> configuration -> play.
Проверяет, что сервер принимает офлайн-ник и пускает в мир.
По завершении просто закрывает сокет (игрок отключится)."""
import socket, struct, uuid, zlib, sys, json

HOST = "Est_efan0.aternos.me"
PORT = 53038
PROTO = 767
NICK = sys.argv[1] if len(sys.argv) > 1 else "TestPlayer"


def varint(n):
    out = b""
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out += bytes([b | 0x80])
        else:
            return out + bytes([b])


def read_varint_from(buf, i):
    num = 0
    shift = 0
    while True:
        b = buf[i]
        i += 1
        num |= (b & 0x7F) << shift
        if not b & 0x80:
            return num, i
        shift += 7


def mcstr(t):
    d = t.encode()
    return varint(len(d)) + d


class Conn:
    def __init__(self, host, port, timeout=25):
        self.s = socket.create_connection((host, port), timeout=timeout)
        self.s.settimeout(timeout)
        self.compression = 0
        self.buf = b""

    def _fill(self, n):
        while len(self.buf) < n:
            chunk = self.s.recv(65536)
            if not chunk:
                raise EOFError("сервер закрыл соединение")
            self.buf += chunk

    def send(self, pid, payload):
        data = varint(pid) + payload
        if self.compression > 0:
            if len(data) >= self.compression:
                body = varint(len(data)) + zlib.compress(data)
            else:
                body = varint(0) + data
        else:
            body = data
        self.s.sendall(varint(len(body)) + body)

    def recv(self):
        while True:
            i = 0
            try:
                _, i = read_varint_from(self.buf, 0)
            except IndexError:
                i = -1
            if i > 0:
                break
            self._fill(len(self.buf) + 1)
        length, i = read_varint_from(self.buf, 0)
        self._fill(i + length)
        frame = self.buf[i:i + length]
        self.buf = self.buf[i + length:]
        if self.compression > 0:
            dlen, j = read_varint_from(frame, 0)
            if dlen == 0:
                frame = frame[j:]
            else:
                frame = zlib.decompress(frame[j:])
        pid, k = read_varint_from(frame, 0)
        return pid, frame[k:]


def read_string(buf, i):
    n, i = read_varint_from(buf, i)
    return buf[i:i + n].decode("utf-8", "replace"), i + n


c = Conn(HOST, PORT)
hs = varint(PROTO) + mcstr(HOST) + struct.pack(">H", PORT) + varint(2)
c.send(0x00, hs)

player_uuid = uuid.uuid3(uuid.NAMESPACE_DNS, "OfflinePlayer:" + NICK)
c.send(0x00, mcstr(NICK) + player_uuid.bytes)

phase = "login"
joined = False
seen_login_success = False
packets = 0
play_ids = []
import time
DEADLINE = time.time() + 55
while not joined and packets < 4000 and time.time() < DEADLINE:
    pid, payload = c.recv()
    packets += 1
    if phase == "login":
        if pid == 0x03:
            thr, _ = read_varint_from(payload, 0)
            c.compression = thr
            print(f"[login] Set Compression: порог {thr} байт")
        elif pid == 0x01:
            print("[login] ❌ Encryption Request — сервер в online-mode")
            sys.exit(2)
        elif pid == 0x02:
            seen_login_success = True
            j = 16
            name, j = read_string(payload, j)
            print(f"[login] ✅ Login Success: сервер принял ник «{name}»")
            c.send(0x03, b"")  # Login Acknowledged
            # Client Information
            c.send(0x00, mcstr("ru_ru") + struct.pack(">b", 8) + varint(0) +
                   b"\x01" + struct.pack(">B", 0x7F) + varint(1) + b"\x00" + b"\x01")
            phase = "configuration"
            print("[login] → перешли в configuration")
        elif pid == 0x00:
            msg, _ = read_string(payload, 0)
            print("[login] ❌ Disconnect:", msg)
            sys.exit(3)
        elif pid == 0x05:
            c.send(0x01, b"\x00")
    elif phase == "configuration":
        if pid == 0x03:  # Finish Configuration
            print("[configuration] ✅ сервер закончил конфигурацию")
            c.send(0x03, b"")
            phase = "play"
            print("[configuration] → перешли в play (мир)")
        elif pid == 0x00:  # Cookie Request
            key, _ = read_string(payload, 0)
            c.send(0x01, mcstr(key) + b"\x00")
        elif pid == 0x02:
            msg, _ = read_string(payload, 0)
            print("[configuration] ❌ Disconnect:", msg)
            sys.exit(4)
        elif pid == 0x04:  # Keep Alive
            c.send(0x04, payload[:8])
    else:  # play
        play_ids.append(pid)
        if len(play_ids) <= 25:
            print(f"[play] пакет 0x{pid:02x} ({len(payload)} байт)")
        if pid == 0x2B:  # Login (Join Game) в 1.21.1
            entity_id = struct.unpack(">i", payload[:4])[0]
            print(f"[play] ✅✅ JOIN GAME получен: entityId={entity_id} — игрок в мире")
            joined = True
        elif pid == 0x1D:  # Disconnect (play)
            msg, _ = read_string(payload, 0)
            print("[play] ❌ Disconnect:", msg)
            sys.exit(5)
        elif pid == 0x26:  # Keep Alive (play)
            c.send(0x18, payload[:8])

print(f"\nИтог: Login Success = {seen_login_success}, вход в мир = {joined}, пакетов обработано = {packets}")
c.s.close()
sys.exit(0 if (seen_login_success and joined) else 1)
