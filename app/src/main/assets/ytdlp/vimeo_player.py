"""Reads Vimeo videos from Vimeo's public player when the normal page wants a sign-in.

It is the player other websites show, so it only has videos whose owner allows that.
"""

import contextlib

from yt_dlp.extractor.vimeo import VimeoIE
from yt_dlp.utils import ExtractorError


class _GetterVimeoIE(VimeoIE, plugin_name='getter'):
    def _real_extract(self, url):
        result = self._read_video(url)
        with contextlib.suppress(Exception):
            self._mark_protected(result)
        return result

    def _mark_protected(self, result):
        """Vimeo's list doesn't say which videos are copy-protected, so the download would only fail later."""
        streams = [f for f in result.get('formats') or [] if 'm3u8' in f.get('protocol', '')]
        first = next((f for f in streams if f.get('height')), None)
        if first and 'METHOD=SAMPLE-AES' in self._download_webpage(
                first['url'], result['id'], note='Checking for copy protection', headers=first.get('http_headers') or {}):
            for stream in streams:
                stream['has_drm'] = True

    def _read_video(self, url):
        try:
            return super()._real_extract(url)
        except ExtractorError as e:
            player = self._player_url(url) if 'logged-in' in str(e) else None
            if not player:
                raise
            try:
                return super()._real_extract(player)
            except ExtractorError:
                pass
            # The sign-in is what the user can do something about.
            raise

    def _player_url(self, url):
        video = self._match_valid_url(url)
        if not video or '//player.' in url:
            return None
        found = video.groupdict()
        unlisted = found.get('unlisted_hash')
        return f'https://player.vimeo.com/video/{found["id"]}' + (f'?h={unlisted}' if unlisted else '')


# Without the plugin's name in it, as it is shown in error messages.
_GetterVimeoIE.IE_NAME = VimeoIE.IE_NAME
