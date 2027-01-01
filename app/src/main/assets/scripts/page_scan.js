(() => {
  const MEDIA = "mp4|m4v|webm|mkv|mov|avi|flv|3gp|ogv|mp3|m4a|m4b|aac|flac|ogg|oga|opus|wav|weba|m3u8|mpd";
  const PICTURES = "jpe?g|png|webp|gif|avif|bmp|svg";
  const isMedia = new RegExp("\\.(?:" + MEDIA + ")(?:[?#]|$)", "i");
  const isPicture = new RegExp("\\.(?:" + PICTURES + ")(?:[?#]|$)", "i");
  const hasMedia = new RegExp("\\.(?:" + MEDIA + ")(?![a-z0-9])", "i");
  const MOST = 4000;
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
  const found = [];
  const known = new Map();

  const add = (url, title, kind, seconds, width, height, base) => {
    try {
      if (!url || typeof url !== "string" || url.length > 4096 || found.length >= MOST) return;
      let at = new URL(url.trim(), base || document.baseURI);
      // Some pages put their own address in front of a whole one: "https://site.comhttps://cdn.com/a.mp3".
      const doubled = /[^.](https?)$/.exec(at.hostname);
      if (doubled && at.pathname.startsWith("//")) at = new URL(doubled[1] + ":" + at.pathname + at.search);
      if (at.protocol !== "http:" && at.protocol !== "https:") return;
      at.hash = "";
      // Some pages give their own address as the one of their video.
      if (at.href === location.href.split("#")[0]) return;
      const text = String(title || "").replace(/\s+/g, " ").trim().slice(0, 200);
      const before = known.get(at.href);
      if (before) {
        // The player knows more about a file than a link to it does.
        if (!before.t && text) before.t = text;
        if (before.k === "link" && kind !== "link" && kind !== "data") before.k = kind;
        return;
      }
      const item = { u: at.href, t: text, k: kind };
      if (seconds > 0 && isFinite(seconds)) item.d = seconds;
      if (width > 0) item.w = width;
      if (height > 0) item.h = height;
      known.set(at.href, item);
      found.push(item);
    } catch (e) {}
  };

  const largestOf = (srcset) => {
    let best = null;
    let most = -1;
    String(srcset || "").split(/,\s+/).forEach((part) => {
      const [url, size] = part.trim().split(/\s+/);
      const value = parseFloat(size) || 1;
      if (url && value > most) {
        best = url;
        most = value;
      }
    });
    return best;
  };

  // What is written next to a player or button, mostly the name of the song.
  const nameNear = (el) => {
    const own = el.getAttribute("title") || el.getAttribute("aria-label") || el.getAttribute("data-title") || el.getAttribute("data-name");
    // Mostly of a button: "Play Some Song".
    if (own) return own.replace(/^(?:play|pause|download|listen to)[\s:]+(?=\S)/i, "");
    let at = el;
    for (let i = 0; i < 3 && at; i++, at = at.parentElement) {
      const text = (at.innerText || "").trim();
      if (text.length >= 160) return "";
      // The length of a song and the words on its buttons are not its name.
      const line = text.split("\n").map((one) => one.trim()).filter((one) => one.length > 2 && !/^(?:[\d:.,/\s-]+|play|pause|listen|stop|mute|share(?: url)?:?|download|volume|loading.*|like)$/i.test(one))[0];
      if (line) return line;
    }
    return "";
  };

  const LINE = new RegExp("(?:https?:)?//[^\\s\"'<>\\\\(){}|^`]+?\\.(?:" + MEDIA + ")(?![a-z0-9])(?:\\?[^\\s\"'<>\\\\)]*)?", "gi");
  const QUOTED = new RegExp("[\"']((?:\\.{0,2}/)?[\\w%~.\\-/]+\\.(?:" + MEDIA + ")(?:\\?[^\"'\\s<>\\\\]*)?)[\"']", "gi");
  const scanText = (raw, base) => {
    if (!raw || raw.length > 4 * 1024 * 1024) return;
    const text = raw.replace(/\\u002f/gi, "/").replace(/\\\//g, "/").replace(/\\u0026/gi, "&").replace(/&amp;/g, "&");
    for (const match of text.matchAll(LINE)) add(match[0], "", "text", 0, 0, 0, base);
    for (const match of text.matchAll(QUOTED)) if (!match[1].startsWith("//")) add(match[1], "", "text", 0, 0, 0, base);
  };

  // Lists of songs are often in the page as data: each with a name, and an address that doesn't say what it leads to.
  const isSoundKey = /^(?:mp3.*|m4a.*|aac.*|ogg.*|audio|audio_?(?:url|src|file)|stream_?url|playback_?url|preview_?url|track_?url|song_?url|media_?url)$/i;
  let steps = 0;
  let looked = 0;
  const first = (value) => (Array.isArray(value) ? first(value[0]) : value && typeof value === "object" ? value.name || value.title : value);
  const nameIn = (data) => {
    const title = first(data.trackTitle || data.track_title || data.songTitle || data.song_title || data.title || data.name);
    if (typeof title !== "string" || !title.trim()) return "";
    const artist = first(data.artistName || data.artist_name || data.artist || data.byArtist || data.artists);
    return typeof artist === "string" && artist.trim() && !title.includes(artist) ? artist + " - " + title : title;
  };
  const scanData = (value, name, key, base, depth) => {
    if (steps++ > 60000 || depth > 14 || value == null) return;
    if (typeof value === "string") {
      if (value.length < 8 || value.length > 4096 || /[\s<>{}]/.test(value)) return;
      // A bare "song.mp3" is mostly only the name of the file.
      if (isMedia.test(value) && value.includes("/")) add(value, name, "data", 0, 0, 0, base);
      else if (isSoundKey.test(key) && /^(?:https?:)?\/\//i.test(value)) add(value, name, "sound", 0, 0, 0, base);
    } else if (Array.isArray(value)) {
      value.forEach((one) => scanData(one, name, key, base, depth + 1));
    } else if (typeof value === "object") {
      const own = nameIn(value) || name;
      Object.keys(value).forEach((inside) => scanData(value[inside], own, inside, base, depth + 1));
    }
  };
  const scanJson = (text, base) => {
    const start = text && text.length < 4 * 1024 * 1024 && text.trimStart()[0];
    if (start !== "{" && start !== "[") return;
    try {
      scanData(JSON.parse(text), "", "", base, 0);
    } catch (e) {}
  };

  const scan = (root, base, depth) => {
    root.querySelectorAll("a[href], area[href]").forEach((a) => {
      const title = a.getAttribute("download") || a.innerText || a.title || a.getAttribute("aria-label");
      add(a.href, title, a.hasAttribute("download") ? "file" : "link", 0, 0, 0, base);
    });
    root.querySelectorAll("video, audio").forEach((el) => {
      const kind = el.tagName === "AUDIO" ? "audio" : "video";
      const name = el.title || el.getAttribute("aria-label") || nameNear(el);
      add(el.currentSrc || el.src, name, kind, el.duration, el.videoWidth, el.videoHeight, base);
      el.querySelectorAll("source[src]").forEach((source) => add(source.src, name, kind, 0, 0, 0, base));
      el.querySelectorAll("track[src]").forEach((track) => add(track.src, track.label || track.srclang, "file", 0, 0, 0, base));
      add(el.poster, "", "image", 0, 0, 0, base);
    });
    root.querySelectorAll("embed[src], object[data]").forEach((el) => {
      const url = el.src || el.data;
      if (url && (isMedia.test(url) || /\.(?:pdf|swf)(?:[?#]|$)/i.test(url))) add(url, nameNear(el), "file", 0, 0, 0, base);
    });
    root.querySelectorAll("img, picture source, input[type=image]").forEach((img) => {
      if (img.naturalWidth && img.naturalWidth < 16) return;
      const url = largestOf(img.srcset || img.getAttribute("data-srcset")) || img.getAttribute("data-original") || img.getAttribute("data-src") ||
        img.getAttribute("data-lazy-src") || img.currentSrc || img.src;
      add(url, img.alt || img.title, "image", 0, img.naturalWidth, img.naturalHeight, base);
    });
    root.querySelectorAll("meta[content]").forEach((meta) => {
      const name = (meta.getAttribute("property") || meta.name || meta.getAttribute("itemprop") || "").toLowerCase();
      if (/^(?:og:(?:video|audio)(?::(?:secure_)?url)?|twitter:player:stream|contenturl)$/.test(name)) add(meta.content, document.title, "text", 0, 0, 0, base);
      else if (/^(?:og:image(?::(?:secure_)?url)?|twitter:image(?::src)?)$/.test(name)) add(meta.content, document.title, "image", 0, 0, 0, base);
    });
    root.querySelectorAll("script[type*=json]").forEach((el) => scanJson(el.textContent, base));
    root.querySelectorAll("script:not([src]), noscript, template").forEach((el) => scanText(el.textContent || el.innerHTML, base));

    root.querySelectorAll("*").forEach((el) => {
      if (looked++ > 12000) return;
      for (const attribute of el.attributes) {
        const value = attribute.value;
        if (value.length < 5 || attribute.name === "href" || attribute.name === "src" || attribute.name === "srcset") continue;
        if (value.length < 4096 && isMedia.test(value) && !/[\s{<]/.test(value)) add(value, nameNear(el), "text", 0, 0, 0, base);
        else if (value.length < 1000000 && attribute.name.startsWith("data-") && /^\s*[{\[]/.test(value)) {
          scanJson(value, base);
          if (hasMedia.test(value)) scanText(value, base);
        } else if (value.length < 200000 && hasMedia.test(value)) scanText(value, base);
      }
      if (looked < 2500) {
        const style = el.style && el.style.backgroundImage ? el.style.backgroundImage : getComputedStyle(el).backgroundImage;
        if (style && style !== "none") for (const match of style.matchAll(/url\(["']?([^"')]+)["']?\)/g)) if (isPicture.test(match[1])) add(match[1], "", "image", 0, 0, 0, base);
      }
      if (el.shadowRoot && depth < 20) {
        try {
          scan(el.shadowRoot, base, depth + 1);
        } catch (e) {}
      }
    });
    root.querySelectorAll("iframe, frame").forEach((frame) => {
      try {
        const inside = frame.contentDocument;
        if (inside && depth < 20) scan(inside, inside.baseURI, depth + 1);
      } catch (e) {}
    });
  };

  try {
    scan(document, document.baseURI, 0);
  } catch (e) {}
  try {
    performance.getEntriesByType("resource").forEach((entry) => {
      if (entry.initiatorType === "video" || entry.initiatorType === "audio" || isMedia.test(entry.name)) add(entry.name, "", "text", 0, 0, 0);
    });
  } catch (e) {}
  return asJson(found);
})();
