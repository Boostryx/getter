"""Lets yt-dlp run YouTube's player code in the phone's WebView, which is far faster than QuickJS.

Getter listens on a private socket, runs the script it is sent and returns what the script printed.
If anything goes wrong here, yt-dlp carries on with QuickJS.

It also keeps what was worked out from YouTube's player, which is the same for every video until YouTube changes it.
yt-dlp can do that too, but leaves it off because it never deletes old players. Getter does (see YtdlpFiles.kt).
"""

import contextlib
import re
import socket
import struct

from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
from yt_dlp.extractor.youtube.jsc.provider import (
    JsChallengeProviderError,
    register_preference,
    register_provider,
)

TIMEOUT_SECONDS = 40

# What the solver says about a player that is too new for it. An older yt-dlp needs an update then.
CANNOT_READ_PLAYER = re.compile(r'found \d+ \w+ function possibilities|no solutions|invalid solutions')

# For QuickJS as well, so it is only slow the first time.
EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True


@register_provider
class GetterWebViewJCP(EJSBaseJCP):
    PROVIDER_NAME = 'webview'
    PROVIDER_VERSION = '1.0.0'
    BUG_REPORT_LOCATION = 'https://github.com/Boostryx/getter/issues'
    JS_RUNTIME_NAME = 'WebView'

    # yt-dlp updates itself and may change what is used here. An error in these three would stop it from reading
    # YouTube at all, so they never raise one; without this class it uses QuickJS.
    def __init__(self, *args, **kwargs):
        self._works = False
        with contextlib.suppress(Exception):
            super().__init__(*args, **kwargs)
            self._works = True
            # Only from here on, so that nothing is kept for other sites.
            if folder := self._setting('cache'):
                self.ie._downloader.params['cachedir'] = folder
            # Without its version number (sts) the player would still be downloaded for each video.
            for key, sts in (self.ie.cache.load('getter', 'sts') or {}).items():
                self.ie._player_cache.setdefault(('youtube-sts', key), sts)

    def is_available(self):
        with contextlib.suppress(Exception):
            return self._works and self._available and bool(self._setting('socket'))
        return False

    def close(self):
        with contextlib.suppress(Exception):
            known = {key[1]: sts for key, sts in self.ie._player_cache.items() if key[0] == 'youtube-sts'}
            if known and known != self.ie.cache.load('getter', 'sts'):
                self.ie.cache.store('getter', 'sts', known)
            super().close()

    def _setting(self, name):
        return self._configuration_arg(name, [''], casesense=True)[0]

    def _real_bulk_solve(self, requests):
        try:
            for response in super()._real_bulk_solve(requests):
                if response.error:
                    self._forget_players(requests)
                yield response
        except Exception as e:
            # A kept player may be to blame, unless WebView was never reached.
            if not isinstance(e.__cause__, OSError):
                self._forget_players(requests)
            raise

    def _forget_players(self, requests):
        for request in requests:
            with contextlib.suppress(Exception):
                self.ie.cache.store(self._CACHE_SECTION, f'player:{request.input.player_url}', None)

    def _run_js_runtime(self, stdin):
        script = stdin.encode()
        try:
            with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as connection:
                connection.settimeout(TIMEOUT_SECONDS)
                connection.connect(self._setting('socket'))
                connection.sendall(struct.pack('>i', len(script)) + script)
                succeeded, length = struct.unpack('>?i', self._read(connection, 5))
                answer = self._read(connection, length).decode()
        except (OSError, struct.error) as e:
            raise JsChallengeProviderError(f'WebView could not be reached: {e}', expected=True) from e
        if not succeeded:
            if CANNOT_READ_PLAYER.search(answer):
                # QuickJS would run the same code, and take half a minute to say the same.
                getattr(self.ie._downloader, '_js_runtimes', {}).pop('quickjs', None)
            raise JsChallengeProviderError(f'WebView could not run the script: {answer}', expected=True)
        return answer

    @staticmethod
    def _read(connection, length):
        data = bytearray()
        while len(data) < length:
            part = connection.recv(length - len(data))
            if not part:
                raise OSError('connection closed')
            data += part
        return bytes(data)


# A new version may ask for methods that are missing here, which would be an error too.
GetterWebViewJCP.__abstractmethods__ = frozenset()


@register_preference(GetterWebViewJCP)
def prefer_webview(*_):
    return 2000
