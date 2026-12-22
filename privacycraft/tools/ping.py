#!/usr/bin/env python3
"""Проверка сервера Minecraft по протоколу Server List Ping (без сторонних библиотек).
Использование: python3 ping.py host:port [protocol]
"""
import json
import socket
import struct
import sys


def varint(n: int) -> bytes:
    out = b""
    while True:
        b = n & 0x7F
        n >>= 7
        if n:
            out += bytes([b | 0x80])
        else:
            return out + bytes([b])


def read_varint(sock) -> int:
    num = 0
    shift = 0
    while True:
        chunk = sock.recv(1)
        if not chunk:
            raise EOFError("соединение закрыто сервером")
        b = chunk[0]
        num |= (b & 0x7F) << shift
        if not b & 0x80:
            return num
        shift += 7


def ping(host: str, port: int, protocol: int = 767, timeout: float = 20.0):
    sock = socket.create_connection((host, port), timeout=timeout)
    sock.settimeout(timeout)
    try:
        handshake = (varint(protocol) + varint(len(host)) + host.encode() +
                     struct.pack(">H", port) + varint(1))
        sock.sendall(varint(len(handshake) + 1) + varint(0) + handshake)
        sock.sendall(varint(1) + varint(0))
        read_varint(sock)          # длина пакета
        read_varint(sock)          # id пакета (0 = status response)
        str_len = read_varint(sock)  # длина строки JSON
        buf = b""
        while len(buf) < str_len:
            chunk = sock.recv(min(65536, str_len - len(buf)))
            if not chunk:
                break
            buf += chunk
        return buf.decode("utf-8", "replace")
    finally:
        sock.close()


if __name__ == "__main__":
    addr = sys.argv[1] if len(sys.argv) > 1 else "Est_efan0.aternos.me:53038"
    proto = int(sys.argv[2]) if len(sys.argv) > 2 else 767
    host, _, port = addr.partition(":")
    try:
        raw = ping(host, int(port or 25565), proto)
        print("ONLINE")
        print(json.dumps(json.loads(raw), ensure_ascii=False, indent=2))
    except Exception as e:
        print(f"OFFLINE_OR_ASLEEP: {type(e).__name__}: {e}")
        sys.exit(1)
