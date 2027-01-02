(() => {
  if (window.__getterMediaSniffer) return;
  window.__getterMediaSniffer = true;
  // Taken before any page script runs; Getter fills in the token and refuses reports without it.
  const host = window.OPDHost;
  const opdToken = '__OPD_BRIDGE_TOKEN__';
  if (!host || typeof host.onMediaFound !== "function") return;

  // A WebView lacks what pages use in Chrome to tell which song is playing. With it they name their songs here too.
  try {
    if (window.isSecureContext && !("mediaSession" in navigator) && !window.MediaMetadata) {
      window.MediaMetadata = class MediaMetadata {
        constructor(init) {
          const from = init || {};
          this.title = String(from.title || "");
          this.artist = String(from.artist || "");
          this.album = String(from.album || "");
          this.artwork = Array.from(from.artwork || []);
        }
      };
      let song = null;
      const session = {
        get metadata() {
          return song;
        },
        set metadata(value) {
          song = value;
          // Some players set the picture or the address of the song only after this.
          setTimeout(() => nameOf(), 400);
        },
        playbackState: "none",
        setActionHandler() {},
        setPositionState() {},
      };
      Object.defineProperty(Navigator.prototype, "mediaSession", { configurable: true, enumerable: true, value: session });
    }
  } catch (e) {}

  // Old script libraries give lists and texts a toJSON of their own, which turns what is sent into something else.
  const asJson = (value) => {
    const owners = [Array.prototype, String.prototype, Object.prototype];
    const theirs = owners.map((one) => Object.getOwnPropertyDescriptor(one, "toJSON"));
    owners.forEach((one) => {
      delete one.toJSON;
    });
    try {
      return JSON.stringify(value);
    } finally {
      owners.forEach((one, i) => theirs[i] && Object.defineProperty(one, "toJSON", theirs[i]));
    }
  };

  const seen = new Set();
  let sent = 0;
  const send = (payload) => {
    // Some music sites stay on one page for hours.
    if (sent > 3000) return;
    sent++;
    try {
      host.onMediaFound(opdToken, asJson(payload));
    } catch (e) {}
  };
  const report = (url, kind, mime, duration) => {
    try {
      if (!url || typeof url !== "string") return;
      if (url.startsWith("blob:")) {
        if (!seen.has("player")) {
          seen.add("player");
          send({ kind: "player", frame: location.href });
        }
        return;
      }
      if (url.startsWith("data:")) return;
      const abs = new URL(url, location.href).href;
      if (!/^https?:/i.test(abs)) return;
      const key = kind + "|" + abs;
      if (seen.has(key)) return;
      seen.add(key);
      send({
        url: abs,
        kind: kind,
        mime: mime || "",
        frame: location.href,
        title: (document.title || "").slice(0, 300),
        duration: duration && isFinite(duration) ? duration : 0,
      });
    } catch (e) {}
  };

  const kindFromText = (text) => {
    if (!text) return null;
    const head = String(text).slice(0, 2048).replace(/^﻿/, "").trimStart();
    if (head.startsWith("#EXTM3U")) return "hls";
    if (/<MPD[\s>]/.test(head)) return "dash";
    return null;
  };
  const kindFromBytes = (bytes) => {
    if (!bytes || !bytes.length) return null;
    let s = "";
    const n = Math.min(bytes.length, 2048);
    for (let i = 0; i < n; i++) s += String.fromCharCode(bytes[i]);
    return kindFromText(s);
  };
  const kindFromType = (ct) => {
    if (/mpegurl/i.test(ct)) return "hls";
    if (/dash\+xml/i.test(ct)) return "dash";
    return null;
  };
  const text4 = (bytes, at) => String.fromCharCode(...bytes.subarray(at, at + 4));
  // Players load a stream in small pieces. Only a file that can be played by itself counts.
  const isWholeFile = (bytes, ct, size) => {
    if (!bytes || bytes.length < 12 || (size > 0 && size < 100 * 1024)) return false;
    if (/mp2t/i.test(ct) || bytes[0] === 0x47) return false;
    if (/mp4|quicktime|m4a|3gpp/i.test(ct) || text4(bytes, 4) === "ftyp") return text4(bytes, 4) === "ftyp" && size > 300 * 1024;
    if (/webm|matroska/i.test(ct)) return bytes[0] === 0x1a && bytes[1] === 0x45 && size > 300 * 1024;
    return true;
  };
  // The length of the whole file, or 0 for an answer that only has a later part of it.
  const sizeOf = (header) => {
    const range = header("content-range");
    if (range) {
      const parts = /bytes\s+(\d+)-\d+\/(\d+)/i.exec(range);
      return parts && parts[1] === "0" ? parseInt(parts[2], 10) : 0;
    }
    return parseInt(header("content-length") || "0", 10);
  };
  const isBinaryMedia = (ct) => /^(video|audio)\//i.test(ct) && !/mpegurl/i.test(ct);

  const origFetch = window.fetch;
  if (typeof origFetch === "function") {
    const wrapped = function (input) {
      const p = origFetch.apply(this, arguments);
      try {
        const reqUrl = typeof input === "string" ? input : (input && input.url) || String(input || "");
        p.then((res) => {
          try {
            if (!res || res.type === "opaque") return;
            const ct = (res.headers.get("content-type") || "").toLowerCase();
            const url = res.url || reqUrl;
            const byType = kindFromType(ct);
            if (byType) return report(url, byType, ct);
            if (!res.body) return;
            if (isBinaryMedia(ct)) {
              const size = sizeOf((name) => res.headers.get(name));
              if (size <= 0) return;
              const start = res.clone().body.getReader();
              start
                .read()
                .then((chunk) => {
                  if (chunk && isWholeFile(chunk.value, ct, size)) report(url, "answer", ct);
                  start.cancel().catch(() => {});
                })
                .catch(() => {});
              return;
            }
            const len = parseInt(res.headers.get("content-length") || "0", 10);
            if (len > 8 * 1024 * 1024) return;
            const reader = res.clone().body.getReader();
            reader
              .read()
              .then((chunk) => {
                const kind = kindFromBytes(chunk && chunk.value);
                if (kind) report(url, kind, ct);
                reader.cancel().catch(() => {});
              })
              .catch(() => {});
          } catch (e) {}
        }, () => {});
      } catch (e) {}
      return p;
    };
    try {
      Object.defineProperty(wrapped, "toString", { value: () => origFetch.toString() });
    } catch (e) {}
    window.fetch = wrapped;
  }

  const XHR = window.XMLHttpRequest && window.XMLHttpRequest.prototype;
  if (XHR) {
    const origOpen = XHR.open;
    const origSend = XHR.send;
    XHR.open = function (method, url) {
      try {
        this.__getterUrl = url;
      } catch (e) {}
      return origOpen.apply(this, arguments);
    };
    XHR.send = function () {
      try {
        this.addEventListener("load", function () {
          try {
            const url = this.responseURL || this.__getterUrl;
            const ct = (this.getResponseHeader("content-type") || "").toLowerCase();
            const byType = kindFromType(ct);
            if (byType) return report(url, byType, ct);
            const rt = this.responseType;
            if (isBinaryMedia(ct)) {
              const size = sizeOf((name) => this.getResponseHeader(name));
              if (size <= 0 || !this.response) return;
              const check = (buffer) => {
                if (isWholeFile(new Uint8Array(buffer), ct, size)) report(url, "answer", ct);
              };
              if (rt === "arraybuffer") check(this.response.slice(0, 64));
              else if (rt === "blob") this.response.slice(0, 64).arrayBuffer().then(check, () => {});
              return;
            }
            let kind = null;
            if (rt === "" || rt === "text") kind = kindFromText(this.responseText);
            else if (rt === "arraybuffer" && this.response) kind = kindFromBytes(new Uint8Array(this.response, 0, Math.min(2048, this.response.byteLength)));
            else if (rt === "json" && typeof this.response === "string") kind = kindFromText(this.response);
            if (kind) report(url, kind, ct);
          } catch (e) {}
        });
      } catch (e) {}
      return origSend.apply(this, arguments);
    };
  }

  // Subtitle files that the page names in its player.
  const reportSubtitles = (el) => {
    try {
      el.querySelectorAll("track[src]").forEach((track) => {
        const kind = track.kind;
        if (kind !== "subtitles" && kind !== "captions") return;
        const url = track.src;
        if (!/^https?:/i.test(url) || seen.has("subtitle|" + url) || seen.size > 2000) return;
        seen.add("subtitle|" + url);
        send({ kind: "subtitle", url: url, lang: track.srclang || "", label: track.label || "" });
      });
    } catch (e) {}
  };

  let lastPlayer = null;
  const onMedia = (e) => {
    try {
      const el = e.target;
      if (!el || !(el instanceof HTMLMediaElement)) return;
      if (e.type !== "loadedmetadata") lastPlayer = el;
      reportSubtitles(el);
      const src = el.currentSrc || el.src;
      if (!src) return;
      const lower = src.toLowerCase().split("?")[0];
      const kind = /\.m3u8?$/.test(lower) ? "hls" : /\.mpd$/.test(lower) ? "dash" : "file";
      report(src, kind, el instanceof HTMLAudioElement ? "audio/*" : "", el.duration);
      if (e.type === "playing") setTimeout(nameOf, 1500);
    } catch (err) {}
  };
  // Music players tell the phone which song is playing. Of a stream, only the player knows the address, so it is left out.
  let lastSong = "";
  const nameOf = () => {
    try {
      const song = navigator.mediaSession && navigator.mediaSession.metadata;
      if (!song || !song.title) return;
      const src = lastPlayer ? lastPlayer.currentSrc || lastPlayer.src || "" : "";
      const url = /^https?:/i.test(src) ? src : "";
      const key = url + "|" + song.artist + "|" + song.title;
      if (key === lastSong) return;
      lastSong = key;
      const pictures = Array.from(song.artwork || []).filter((one) => one && one.src);
      const picture = pictures.length ? new URL(pictures[pictures.length - 1].src, location.href).href : "";
      const text = (value) => {
        let plain = String(value || "");
        try {
          // Some pages give "Today&#39;s Hits" as the name.
          if (/&#?\w+;/.test(plain)) plain = new DOMParser().parseFromString(plain, "text/html").body.textContent;
        } catch (err) {}
        return plain.slice(0, 200);
      };
      send({ kind: "song", url: url, title: text(song.title), artist: text(song.artist), album: text(song.album), picture: picture.slice(0, 2000) });
    } catch (err) {}
  };
  ["loadedmetadata", "play", "playing"].forEach((t) => document.addEventListener(t, onMedia, true));
  // Many music sites play with a player that isn't part of the page, so its events never reach the page.
  try {
    const proto = window.HTMLMediaElement && window.HTMLMediaElement.prototype;
    const origPlay = proto && proto.play;
    if (origPlay) {
      const hidden = new WeakSet();
      const play = function () {
        try {
          if (!this.isConnected && !hidden.has(this)) {
            hidden.add(this);
            ["loadedmetadata", "playing"].forEach((t) => this.addEventListener(t, onMedia));
            onMedia({ target: this });
          }
        } catch (e) {}
        return origPlay.apply(this, arguments);
      };
      try {
        Object.defineProperty(play, "toString", { value: () => origPlay.toString() });
      } catch (e) {}
      proto.play = play;
    }
  } catch (e) {}

  const sentPlaylists = new Set();
  let textBytes = 0;
  const sendPlaylist = (url, text, role, variant) => {
    try {
      if (!url || typeof url !== "string" || typeof text !== "string") return;
      if (!/^https?:/i.test(url) || !text.startsWith("#EXTM3U")) return;
      if (text.length > 4 * 1024 * 1024 || textBytes > 16 * 1024 * 1024) return;
      const key = role + "|" + url + (variant ? "|" + variant : "");
      if (sentPlaylists.has(key)) return;
      sentPlaylists.add(key);
      textBytes += text.length;
      send({ kind: "hls-text", url: url, role: role, text: text, frame: location.href, title: (document.title || "").slice(0, 300) });
    } catch (e) {}
  };
  const rawBody = (details) => {
    try {
      if (details && typeof details.responseText === "string" && (details.responseType === "" || details.responseType === "text")) return details.responseText;
    } catch (e) {}
    return null;
  };
  const serverSentPlaylist = (data) => {
    const raw = rawBody(data && data.networkDetails);
    return raw != null && raw.replace(/^﻿/, "").trimStart().startsWith("#EXTM3U");
  };
  const q = (v) => '"' + String(v).replace(/"/g, "'") + '"';
  const masterText = (data, audioUrl) => {
    const lines = ["#EXTM3U"];
    const tracks = [].concat(
      (data.audioTracks || []).map((t) => ["AUDIO", t]),
      (data.subtitles || []).map((t) => ["SUBTITLES", t])
    );
    tracks.forEach(([type, t]) => {
      if (!t || !t.url) return;
      const a = ["TYPE=" + type, "GROUP-ID=" + q(t.groupId || (t.attrs && t.attrs["GROUP-ID"]) || type.toLowerCase())];
      a.push("NAME=" + q(t.name || (t.attrs && t.attrs.NAME) || t.lang || type.toLowerCase()));
      if (t.lang) a.push("LANGUAGE=" + q(t.lang));
      const isDefault = type === "AUDIO" && audioUrl ? t.url === audioUrl : !!t.default;
      a.push("DEFAULT=" + (isDefault ? "YES" : "NO"));
      a.push("AUTOSELECT=" + (t.autoselect || isDefault ? "YES" : "NO"));
      a.push("URI=" + q(t.url));
      lines.push("#EXT-X-MEDIA:" + a.join(","));
    });
    (data.levels || []).forEach((l) => {
      if (!l || !l.url) return;
      const attrs = l.attrs || {};
      const a = ["BANDWIDTH=" + (Math.round(l.bitrate || attrs.BANDWIDTH || 0) || 1)];
      if (l.width && l.height) a.push("RESOLUTION=" + l.width + "x" + l.height);
      const codecs = [l.videoCodec, l.audioCodec].filter(Boolean).join(",") || attrs.CODECS;
      if (codecs) a.push("CODECS=" + q(codecs));
      if (attrs["FRAME-RATE"]) a.push("FRAME-RATE=" + attrs["FRAME-RATE"]);
      if (attrs.AUDIO) a.push("AUDIO=" + q(attrs.AUDIO));
      if (attrs.SUBTITLES) a.push("SUBTITLES=" + q(attrs.SUBTITLES));
      if (l.name || attrs.NAME) a.push("NAME=" + q(l.name || attrs.NAME));
      const urls = Array.isArray(l.url) ? l.url : [l.url];
      lines.push("#EXT-X-STREAM-INF:" + a.join(","), urls[0]);
    });
    return lines.length > 1 ? lines.join("\n") + "\n" : null;
  };
  const awaited = new Map();
  const settle = (url) => {
    const done = awaited.get(url);
    if (done) {
      awaited.delete(url);
      done();
    }
  };
  const playlistUrl = (u) => (Array.isArray(u) ? u[0] : u);
  const fetchOtherPlaylists = (H, player, masterUrl) => {
    let helper = null;
    try {
      const cfg = Object.assign({}, player.userConfig || {}, { autoStartLoad: false, debug: false, enableWorker: false });
      helper = new H(cfg);
      helper.__getterHelper = true;
    } catch (e) {
      return;
    }
    const finish = () => {
      try {
        helper.destroy();
      } catch (e) {}
    };
    const stop = setTimeout(finish, 90000);
    helper.__getterOnManifest = async (data) => {
      try {
        const jobs = [];
        (data.levels || []).forEach((l, i) => {
          const url = playlistUrl(l && l.url);
          if (url && !sentPlaylists.has("media|" + url)) {
            jobs.push([url, "hlsLevelLoading", { id: 0, level: i, pathwayId: l.pathwayId || ".", url: url, deliveryDirectives: null, levelInfo: (helper.levels || [])[i] || l }]);
          }
        });
        (data.audioTracks || []).forEach((t, i) => {
          if (t && t.url && !sentPlaylists.has("media|" + t.url)) {
            jobs.push([t.url, "hlsAudioTrackLoading", { id: i, groupId: t.groupId, url: t.url, deliveryDirectives: null, track: t }]);
          }
        });
        for (const [url, event, payload] of jobs.slice(0, 24)) {
          await new Promise((resolve) => {
            const timer = setTimeout(() => settle(url), 12000);
            awaited.set(url, () => {
              clearTimeout(timer);
              resolve();
            });
            try {
              helper.trigger(event, payload);
            } catch (e) {
              settle(url);
            }
          });
        }
      } catch (e) {}
      clearTimeout(stop);
      finish();
    };
    try {
      helper.loadSource(masterUrl);
    } catch (e) {
      clearTimeout(stop);
      finish();
    }
  };
  const decodedMasters = new WeakMap();
  const onHlsEvent = (H, hls, event, data) => {
    if (!data) return;
    if (event === "hlsAudioTrackSwitched") {
      const manifest = hls && decodedMasters.get(hls);
      if (!manifest || hls.__getterHelper) return;
      const track = (hls.audioTracks || [])[data.id] || data;
      if (track && track.url) sendPlaylist(manifest.url, masterText(manifest, track.url), "master", track.url);
      return;
    }
    if (event === "hlsManifestLoaded") {
      if (hls && hls.__getterOnManifest) {
        const go = hls.__getterOnManifest;
        hls.__getterOnManifest = null;
        setTimeout(() => go(data), 0);
      }
      if (serverSentPlaylist(data)) return;
      const levels = data.levels || [];
      if (!levels.length || (levels.length === 1 && playlistUrl(levels[0].url) === data.url && !(data.audioTracks || []).length)) return;
      sendPlaylist(data.url, masterText(data), "master");
      if (hls && !hls.__getterHelper) decodedMasters.set(hls, data);
      if (hls && !hls.__getterHelper && !hls.__getterFilled) {
        hls.__getterFilled = true;
        setTimeout(() => fetchOtherPlaylists(H, hls, data.url), 4000);
      }
    } else if (event === "hlsLevelLoaded" || event === "hlsAudioTrackLoaded" || event === "hlsSubtitleTrackLoaded") {
      const d = data.details;
      const url = d && d.url;
      if (d && !d.live && !serverSentPlaylist(data)) sendPlaylist(url, d.m3u8, "media");
      if (url) settle(url);
    } else if (event === "hlsError" && data.context && data.context.url) {
      settle(data.context.url);
    }
  };
  const hookHls = (H) => {
    try {
      if (!H || typeof H !== "function" || !H.prototype) return;
      const proto = H.prototype;
      if (proto.__getterHooked || typeof proto.trigger !== "function") return;
      Object.defineProperty(proto, "__getterHooked", { value: true });
      const origTrigger = proto.trigger;
      proto.trigger = function (event, data) {
        try {
          onHlsEvent(H, this, event, data);
        } catch (e) {}
        return origTrigger.apply(this, arguments);
      };
    } catch (e) {}
  };
  try {
    let hlsRef = window.Hls;
    hookHls(hlsRef);
    const desc = Object.getOwnPropertyDescriptor(window, "Hls");
    if (!desc || desc.configurable) {
      Object.defineProperty(window, "Hls", {
        configurable: true,
        enumerable: true,
        get: () => hlsRef,
        set: (v) => {
          hlsRef = v;
          hookHls(v);
        },
      });
    }
  } catch (e) {}

  try {
    const MS = window.MediaSource || window.ManagedMediaSource;
    if (MS && MS.prototype && MS.prototype.addSourceBuffer) {
      const origAdd = MS.prototype.addSourceBuffer;
      MS.prototype.addSourceBuffer = function () {
        if (!seen.has("player")) {
          seen.add("player");
          send({ kind: "player", frame: location.href });
        }
        return origAdd.apply(this, arguments);
      };
    }
  } catch (e) {}

  // Going back can show a page as it was left. Nothing loads again then, so Getter brings back what it had found.
  if (window === window.top) {
    window.addEventListener("pageshow", (event) => {
      if (event.persisted) send({ kind: "back", url: location.href });
    });
  }

  // Players are often in a frame of another site, where the page itself can't look.
  if (window !== window.top) {
    const inFrame = new RegExp("(?:https?:)?//[^\\s\"'<>\\\\(){}|^`]+?\\.(?:mp4|m4v|webm|mkv|mp3|m4a|flac|ogg|opus|wav|m3u8|mpd)(?![a-z0-9])(?:\\?[^\\s\"'<>\\\\)]*)?", "gi");
    const look = () => {
      try {
        document.querySelectorAll("video, audio, source[src]").forEach((el) => {
          const src = el.currentSrc || el.src;
          if (src && !src.startsWith("blob:")) report(src, "answer", el.tagName === "AUDIO" ? "audio/mpeg" : "", el.duration);
        });
        let left = 1024 * 1024;
        document.querySelectorAll("script:not([src])").forEach((el) => {
          const text = el.textContent || "";
          left -= text.length;
          if (left < 0) return;
          const plain = text.replace(/\\u002f/gi, "/").replace(/\\\//g, "/").replace(/\\u0026/gi, "&");
          for (const match of plain.matchAll(inFrame)) report(match[0], "answer", "");
        });
      } catch (e) {}
    };
    window.addEventListener("load", () => setTimeout(look, 1500));
  }
})();
