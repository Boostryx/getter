"""Lets yt-dlp read pages through the phone's WebView when a site turns yt-dlp's own connection away.

Some sites only accept connections that look like a browser's. yt-dlp can imitate one with curl_cffi, which
isn't available for Getter's Python, but WebView is a real browser. The normal connection always goes first,
so sites that accept it work as before. If WebView can't help either, the first error is kept.
"""

import base64
import contextlib
import http.client
import io
import json
import urllib.parse

from yt_dlp.networking._urllib import UrllibRH
from yt_dlp.networking.common import Response, register_preference, register_rh
from yt_dlp.networking.exceptions import HTTPError, TransportError
from yt_dlp.networking.impersonate import ImpersonateRequestHandler, ImpersonateTarget
from yt_dlp_plugins.extractor._getter import PAGE, ask

BLOCKED = (403, 429, 503)
# Fastly sends this in place of the page, as if nothing were wrong.
CHALLENGE = b'<title>Client Challenge</title>'

# WebView sets these itself, or a page isn't allowed to.
BROWSER_HEADERS = {
    'accept-encoding', 'connection', 'content-length', 'cookie', 'host', 'origin', 'referer', 'user-agent',
}


@register_rh
class GetterWebViewRH(ImpersonateRequestHandler, UrllibRH):
    RH_NAME = 'webview'
    _SUPPORTED_IMPERSONATE_TARGET_MAP = {ImpersonateTarget('chrome', None, 'android'): None}

    def __init__(self, **kwargs):
        super().__init__(**kwargs)
        self._socket = None
        self._refused = set()
        with contextlib.suppress(Exception):
            self._socket = self._logger._ydl.params['extractor_args']['getterpages']['socket'][0]
        if not self._socket:
            # Then yt-dlp must know that there is no browser to imitate.
            self.supported_targets = ()

    def _check_extensions(self, extensions):
        super()._check_extensions(extensions)
        extensions.pop('impersonate', None)

    def _send(self, request):
        try:
            response = super()._send(request)
            if not self._wants_browser(request) or not self._is_small_page(response):
                return response
            body = response.read()
            response = Response(io.BytesIO(body), response.url, response.headers, response.status, response.reason)
            if CHALLENGE not in body:
                return response
            raise HTTPError(response)
        except (HTTPError, TransportError) as e:
            answer = None
            with contextlib.suppress(Exception):
                if self._is_blocked(request, e):
                    answer = self._read_in_webview(request, e)
            if not answer and isinstance(e, HTTPError) and e.status < 400:
                return e.response
            if not answer:
                raise
        if answer.status >= 400:
            raise HTTPError(answer)
        return answer

    @staticmethod
    def _wants_browser(request):
        return bool(request.extensions.get('impersonate'))

    @staticmethod
    def _is_small_page(response):
        length = response.headers.get('Content-Length', '')
        return length.isdigit() and int(length) < 20_000 and 'html' in response.headers.get('Content-Type', '')

    def _is_blocked(self, request, error):
        """Whether the site refused the connection itself, and not what was asked for."""
        if (
            not self._socket
            or request.method not in ('GET', 'POST')
            or urllib.parse.urlsplit(request.url).scheme not in ('http', 'https')
            or 'Range' in request.headers
            or request.proxies
        ):
            return False
        if isinstance(error, HTTPError):
            if self._wants_browser(request):
                return error.status in BLOCKED or error.status < 400
            return error.status == 403 and 'cf-mitigated' in error.response.headers
        return self._wants_browser(request) and any(
            isinstance(cause, (http.client.RemoteDisconnected, ConnectionResetError))
            for cause in (error.cause, getattr(error.cause, 'reason', None)))

    def _read_in_webview(self, request, error):
        # The site may have sent yt-dlp on to another address first.
        url = error.response.url if isinstance(error, HTTPError) and request.method == 'GET' else request.url
        host = urllib.parse.urlsplit(url).netloc
        if host in self._refused:
            return None
        data = request.data
        if data is not None and not isinstance(data, bytes):
            data = b''.join(data)
        succeeded, answer = ask(self._socket, PAGE, json.dumps({
            'url': url,
            'method': request.method,
            'headers': {k: v for k, v in request.headers.items() if k.lower() not in BROWSER_HEADERS},
            'referer': request.headers.get('Referer'),
            'body': base64.b64encode(data).decode() if data is not None else None,
        }).encode())
        page = json.loads(answer) if succeeded else None
        body = base64.b64decode(page['body']) if page else b''
        if not page or page['status'] in BLOCKED or CHALLENGE in body:
            self._refused.add(host)
            return None
        return Response(
            io.BytesIO(body), page['url'], page['headers'], page['status'],
            extensions={'impersonate': request.extensions.get('impersonate')})


@register_preference(GetterWebViewRH)
def prefer_webview(*_):
    return 50
