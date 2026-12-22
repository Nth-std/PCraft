#!/usr/bin/env python3
"""Проверка входа на сервер по нику так, как это делает клиент Minecraft 1.21.1.
Ничего не ломает: логин-хендшейк, затем immediate disconnect."""
import socket, struct, uuid, sys, time

HOST, PORT = "Est_efan0.aternos.me", 53038
NICK = sys.argv[1] if len(sys.argv) > 1 else "TestPlayer"
PROTO = 767

def varint(n):
    out = b""
    while True:
        b = n & 0x7F; n >>= 7
        if n: out += bytes([b | 0x80])
        else: return out + bytes([b])

def read_varint(s):
    num = 0; shift = 0
    while True:
        b = s.recv(1)
        if not b: raise EOFError("closed")
        b = b[0]; num |= (b & 0x7F) << shift
        if not b & 0x80: return num
        shift += 7

def mcstr(t):
    d = t.encode()
    return varint(len(d)) + d

def send(sock, pid, payload):
    data = varint(pid) + payload
    sock.sendall(varint(len(data)) + data)

def recv_packet(sock, compressed=False):
    length = read_varint(sock)
    buf = b""
    while len(buf) < length:
        c = sock.recv(length - len(buf))
        if not c: break
        buf += c
    if compressed:
        # data length varint + (возможно zlib)
        i = 0; dlen = 0; shift = 0
        while True:
            b = buf[i]; i += 1; dlen |= (b & 0x7F) << shift
            if not b & 0x80: break
            shift += 7
        if dlen == 0:
            buf = buf[i:]
        else:
            import zlib
            buf = zlib.decompress(buf[i:])
    # packet id
    i = 0; pid = 0; shift = 0
    while True:
        b = buf[i]; i += 1; pid |= (b & 0x7F) << shift
        if not b & 0x80: break
        shift += 7
    return pid, buf[i:]

s = socket.create_connection((HOST, PORT), timeout=20)
s.settimeout(20)

# 1. Handshake (next state = 2 login)
hs = varint(PROTO) + mcstr(HOST) + struct.pack(">H", PORT) + varint(2)
send(s, 0x00, hs)

# 2. Login Start: name + UUID
player_uuid = uuid.uuid3(uuid.NAMESPACE_DNS, "OfflinePlayer:" + NICK)
send(s, 0x00, mcstr(NICK) + player_uuid.bytes)

compressed = False
deadline = time.time() + 30
while time.time() < deadline:
    pid, payload = recv_packet(s, compressed)
    if pid == 0x03:  # Set Compression
        compressed = True
        print("→ сервер включил сжатие (нормально)")
        continue
    if pid == 0x01:  # Encryption Request => online-mode
        print("❌ ENCRYPTION REQUEST — сервер в online-mode, вход по нику невозможен")
        sys.exit(2)
    if pid == 0x02:  # Login Success
        print(f"✅ LOGIN SUCCESS — сервер принял ник «{NICK}» (UUID {player_uuid})")
        # после успеха шлём Login Acknowledged (0x03) и заходим в configuration
        send(s, 0x03, b"")
        continue
    if pid == 0x00:  # Disconnect
        i = 0; ln = 0; shift = 0
        while True:
            b = payload[i]; i += 1; ln |= (b & 0x7F) << shift
            if not b & 0x80: break
            shift += 7
        print("❌ DISCONNECT:", payload[i:i+ln].decode("utf-8", "replace"))
        sys.exit(3)
    if pid == 0x05:  # Cookie Request (1.20.5+)
        key_id = payload
        # Cookie Response: key (Identifier) + has_payload=false
        send(s, 0x04, mcstr("minecraft:server_cookie") + b"\x00")
        print("→ ответили на Cookie Request")
        continue
    if pid == 0x04:  # Login Plugin Request — отвечаем «не понимаю»
        i = 0; mid = 0; shift = 0
        while True:
            b = payload[i]; i += 1; mid |= (b & 0x7F) << shift
            if not b & 0x80: break
            shift += 7
        print("→ Login Plugin Request, отвечаем successfully=false")
        send(s, 0x02, varint(mid) + b"\x00")
        continue
    print(f"→ пакет 0x{pid:02x} в login-фазе (длина {len(payload)})")
print("(проверка логина завершена)")
s.close()
