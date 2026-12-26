"""Makes the SoundCloud search fast.

yt-dlp asks the server about the cover picture of every song it lists, one after
the other, only to learn the ending of the largest one. Getter shows a small one.
"""

from yt_dlp.extractor.soundcloud import SoundcloudSearchIE


class _GetterSoundcloudSearchIE(SoundcloudSearchIE, plugin_name='getter'):
    def _request_webpage(self, url_or_request, video_id, note=None, *args, **kwargs):
        if note == 'Checking thumbnail extension':
            return True
        return super()._request_webpage(url_or_request, video_id, note, *args, **kwargs)
