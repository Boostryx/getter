(function() {
    'use strict';
    // Lets Getter save blob: and data: downloads, which the download manager can't fetch itself.
    // It remembers blobs the page hands out as blob: links (pages often free the link right after
    // the click), notes the name in <a download="...">, and on Getter's request reads a blob in
    // pieces and passes each piece to OPDHost with the one-time token Getter issued.
    if (window.__opdBlobBridge) return;
    window.__opdBlobBridge = true;

    var host = window.OPDHost;
    var HOLD_AFTER_REVOKE_MS = 60000;
    var MAX_HELD_REVOKED_BYTES = 256 * 1024 * 1024;
    var MAX_NAMES = 40;

    var blobsByUrl = new Map(); // blob: url -> { blob, revokedAt }
    var namesByKey = new Map(); // link key -> { name, at }
    var pending = new Map();    // token -> blob

    function prune() {
        var now = Date.now();
        var heldBytes = 0;
        var revoked = [];
        blobsByUrl.forEach(function(entry, url) {
            if (!entry.revokedAt) return;
            if (now - entry.revokedAt > HOLD_AFTER_REVOKE_MS) {
                blobsByUrl.delete(url);
            } else {
                heldBytes += entry.blob.size || 0;
                revoked.push(url);
            }
        });
        while (heldBytes > MAX_HELD_REVOKED_BYTES && revoked.length) {
            var oldest = revoked.shift();
            var e = blobsByUrl.get(oldest);
            if (e) heldBytes -= e.blob.size || 0;
            blobsByUrl.delete(oldest);
        }
    }

    try {
        var origCreate = URL.createObjectURL;
        var origRevoke = URL.revokeObjectURL;
        if (typeof origCreate === 'function' && typeof origRevoke === 'function') {
            URL.createObjectURL = function(obj) {
                var url = origCreate.apply(this, arguments);
                try {
                    if (typeof Blob !== 'undefined' && obj instanceof Blob) {
                        blobsByUrl.set(url, { blob: obj, revokedAt: 0 });
                    }
                } catch (_) {}
                return url;
            };
            URL.revokeObjectURL = function(url) {
                try {
                    var entry = blobsByUrl.get(String(url));
                    if (entry) {
                        entry.revokedAt = Date.now();
                        prune();
                    }
                } catch (_) {}
                return origRevoke.apply(this, arguments);
            };
        }
    } catch (_) {}

    function keyFor(href) {
        return href.length > 200 ? href.slice(0, 200) + '|' + href.length : href;
    }

    function noteAnchor(a) {
        try {
            if (!a || !a.getAttribute) return;
            var name = a.getAttribute('download');
            if (name === null) return;
            var href = String(a.href || '');
            if (href.indexOf('blob:') !== 0 && href.indexOf('data:') !== 0) return;
            namesByKey.set(keyFor(href), { name: String(name), at: Date.now() });
            if (namesByKey.size > MAX_NAMES) {
                namesByKey.delete(namesByKey.keys().next().value);
            }
        } catch (_) {}
    }

    try {
        document.addEventListener('click', function(ev) {
            var t = ev.target;
            while (t && t.nodeName !== 'A') t = t.parentNode;
            noteAnchor(t);
        }, true);
        var origClick = HTMLAnchorElement.prototype.click;
        HTMLAnchorElement.prototype.click = function() {
            noteAnchor(this);
            return origClick.apply(this, arguments);
        };
        // Pages also send a click event to a link that was never added to the page, which the
        // listener above can't see.
        var origDispatch = HTMLAnchorElement.prototype.dispatchEvent;
        HTMLAnchorElement.prototype.dispatchEvent = function(ev) {
            if (ev && ev.type === 'click') noteAnchor(this);
            return origDispatch.apply(this, arguments);
        };
    } catch (_) {}

    function nameFor(href) {
        var e = namesByKey.get(keyFor(String(href || '')));
        return e ? e.name : '';
    }

    function fail(token, message) {
        pending.delete(token);
        try { host.onBlobError(token, String(message || 'error')); } catch (_) {}
    }

    // Takes a key that Getter already shortened the way keyFor does, so a long data: link isn't sent whole.
    window.__opdDownloadNameFor = function(key) {
        var e = namesByKey.get(String(key || ''));
        return e ? e.name : '';
    };

    window.__opdBlobBegin = function(token, url) {
        if (!host) return false;
        var entry = blobsByUrl.get(url);
        var source = entry ? Promise.resolve(entry.blob) : fetch(url).then(function(r) {
            if (!r.ok) throw new Error('HTTP ' + r.status);
            return r.blob();
        });
        source.then(function(blob) {
            pending.set(token, blob);
            host.onBlobMeta(token, blob.size, blob.type || '', nameFor(url));
        }).catch(function(err) {
            fail(token, err && err.message ? err.message : err);
        });
        return true;
    };

    window.__opdBlobPull = function(token, chunkSize) {
        var blob = pending.get(token);
        if (!blob) { fail(token, 'gone'); return; }
        var size = blob.size;
        var step = Math.max(65536, chunkSize | 0);
        var offset = 0;
        var index = 0;
        function next() {
            if (!pending.has(token)) return;
            if (offset >= size) {
                pending.delete(token);
                try { host.onBlobDone(token, index); } catch (_) {}
                return;
            }
            var slice = blob.slice(offset, Math.min(offset + step, size));
            var reader = new FileReader();
            reader.onload = function() {
                var text = String(reader.result || '');
                var comma = text.indexOf(',');
                var accepted = false;
                try {
                    accepted = host.onBlobChunk(token, index, comma >= 0 ? text.substring(comma + 1) : '');
                } catch (_) {}
                if (!accepted) { pending.delete(token); return; }
                offset += slice.size;
                index++;
                setTimeout(next, 0);
            };
            reader.onerror = function() { fail(token, 'read failed'); };
            reader.readAsDataURL(slice);
        }
        next();
    };

    window.__opdBlobCancel = function(token) {
        pending.delete(token);
    };
})();
