"""Asks Getter for something over its private socket (see YtdlpHelper.kt). Used by the plugins next to this file."""

import socket
import struct

TIMEOUT_SECONDS = 40

SCRIPT = b'S'
PAGE = b'P'


def ask(path, kind, question):
    """Returns whether it worked, and the answer or the error. Raises OSError when Getter can't be reached."""
    try:
        with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as connection:
            connection.settimeout(TIMEOUT_SECONDS)
            connection.connect(path)
            connection.sendall(kind + struct.pack('>i', len(question)) + question)
            succeeded, length = struct.unpack('>?i', _read(connection, 5))
            return succeeded, _read(connection, length).decode()
    except struct.error as e:
        raise OSError(str(e)) from e


def _read(connection, length):
    data = bytearray()
    while len(data) < length:
        part = connection.recv(length - len(data))
        if not part:
            raise OSError('connection closed')
        data += part
    return bytes(data)
