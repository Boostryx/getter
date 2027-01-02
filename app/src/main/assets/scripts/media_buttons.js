(() => {
  if (window.__getterMediaButtons) return;
  Object.defineProperty(window, "__getterMediaButtons", { value: true });
  const host = window.OPDHost;
  const opdToken = "__OPD_BRIDGE_TOKEN__";
  if (!host || typeof host.onMediaButton !== "function") return;

  const SIZE = 38;
  const LOOK_AGAIN_MS = 700;
  // Smaller ones are mostly previews.
  const LEAST_WIDTH = 140;
  const LEAST_HEIGHT = 78;
  const MOST = 8;
  const SVG = "http://www.w3.org/2000/svg";

  const media = new Set();
  const buttons = new Map();
  let root = null;
  let layer = null;

  const note = (e) => {
    const el = e.target;
    if (el instanceof HTMLMediaElement) media.add(el);
  };
  const EVENTS = ["loadstart", "loadedmetadata", "play", "playing"];
  EVENTS.forEach((t) => document.addEventListener(t, note, true));
  // The events of a player inside a component of the page don't come out of it.
  try {
    const attach = Element.prototype.attachShadow;
    const attachShadow = function () {
      const inside = attach.apply(this, arguments);
      try {
        EVENTS.forEach((t) => inside.addEventListener(t, note, true));
      } catch (e) {}
      return inside;
    };
    Object.defineProperty(attachShadow, "toString", { value: () => attach.toString() });
    Element.prototype.attachShadow = attachShadow;
  } catch (e) {}

  const parentOf = (el) => el.parentElement || (el.getRootNode && el.getRootNode().host) || null;
  const topAt = (x, y) => {
    let at = document.elementFromPoint(x, y);
    while (at && at.shadowRoot && at !== root) {
      const inner = at.shadowRoot.elementFromPoint(x, y);
      if (!inner || inner === at) break;
      at = inner;
    }
    return at;
  };
  const seenPart = (rect) => {
    const left = Math.max(rect.left, 0);
    const top = Math.max(rect.top, 0);
    return { left: left, top: top, width: Math.min(rect.right, innerWidth) - left, height: Math.min(rect.bottom, innerHeight) - top };
  };
  // Controls lie on the player too, but a window of the page covers far more than that.
  const isCovered = (el, rect) => {
    const part = seenPart(rect);
    const top = topAt(part.left + part.width / 2, part.top + part.height / 2);
    if (!top || top === root || top === el) return false;
    const above = new Set();
    for (let at = el; at; at = parentOf(at)) above.add(at);
    let shared = top;
    while (shared && !above.has(shared)) shared = parentOf(shared);
    if (!shared) return true;
    const size = shared.getBoundingClientRect();
    return size.width * size.height > 2.5 * rect.width * rect.height + 20000;
  };
  const isPinned = (el) => {
    for (let at = el; at; at = parentOf(at)) {
      const position = getComputedStyle(at).position;
      if (position === "fixed" || position === "sticky") return true;
    }
    return false;
  };
  const addressOf = (el) => {
    const source = el.querySelector("source[src]");
    return el.currentSrc || el.src || (source ? source.src : "");
  };
  const wantsButton = (el) => {
    const isSound = el instanceof HTMLAudioElement;
    if (!el.isConnected || (isSound && !el.controls)) return false;
    // With copy protection nothing can be saved.
    if (el.mediaKeys || (!addressOf(el) && !el.srcObject && el.readyState === 0)) return false;
    // A camera or a call.
    if (el.srcObject && typeof MediaStream !== "undefined" && el.srcObject instanceof MediaStream) return false;
    const rect = el.getBoundingClientRect();
    const part = seenPart(rect);
    if (rect.width < LEAST_WIDTH || (!isSound && rect.height < LEAST_HEIGHT)) return false;
    if (part.width < SIZE * 2 || part.height < (isSound ? 20 : SIZE * 1.5)) return false;
    const style = getComputedStyle(el);
    return style.visibility === "visible" && Number(style.opacity) > 0.05 && !isCovered(el, rect);
  };

  const icon = () => {
    const svg = document.createElementNS(SVG, "svg");
    svg.setAttribute("viewBox", "0 0 24 24");
    svg.setAttribute("width", "22");
    svg.setAttribute("height", "22");
    const path = document.createElementNS(SVG, "path");
    path.setAttribute("d", "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z");
    path.setAttribute("fill", "#fff");
    svg.appendChild(path);
    return svg;
  };
  const style = (el, values) => Object.keys(values).forEach((name) => el.style.setProperty(name, values[name], "important"));
  const makeRoot = () => {
    root = document.createElement("div");
    style(root, {
      all: "initial", position: "absolute", left: "0", top: "0", width: "0", height: "0", "z-index": "2147483647", "pointer-events": "none",
    });
    const attach = Element.prototype.attachShadow;
    layer = attach.call(root, { mode: "closed" });
    // Not on paper or in a PDF.
    window.addEventListener("beforeprint", () => style(root, { display: "none" }));
    window.addEventListener("afterprint", () => style(root, { display: "inline" }));
  };
  const makeButton = (el) => {
    const button = document.createElement("div");
    style(button, {
      position: "absolute", left: "0", top: "0", width: SIZE + "px", height: SIZE + "px", display: "flex", "align-items": "center",
      "justify-content": "center", "border-radius": "50%", background: "rgba(18,26,40,.82)", border: "1.5px solid rgba(255,255,255,.55)",
      "box-sizing": "border-box", "pointer-events": "auto", "touch-action": "none", transition: "opacity .3s", "will-change": "transform",
    });
    button.appendChild(icon());
    layer.appendChild(button);
    return { node: button, x: 0, y: 0, dx: 0, dy: 0, isPinned: false, shownAt: Date.now(), el: el };
  };

  // Changing the style only when something moved keeps long pages smooth.
  const place = () => {
    if (!root || !buttons.size) return;
    const origin = root.getBoundingClientRect();
    const at = [];
    buttons.forEach((one) => at.push([one, one.el.getBoundingClientRect()]));
    for (const [one, rect] of at) {
      const isSound = one.el instanceof HTMLAudioElement;
      const right = Math.min(rect.right, innerWidth);
      // Below the line where players have their own buttons.
      const down = isSound ? -SIZE - 2 : Math.min(54, rect.height * 0.26);
      const width = innerWidth - SIZE - 2;
      one.x = Math.max(2, Math.min(right - SIZE - 8 + one.dx, width));
      one.y = rect.top + down + one.dy;
      if (isSound && one.y < 2 && !one.dy) one.y = rect.bottom + 2;
      const moved = one.isPinned ? [one.x, one.y] : [one.x - origin.left, one.y - origin.top];
      const transform = "translate(" + Math.round(moved[0]) + "px," + Math.round(moved[1]) + "px)";
      if (one.last !== transform) {
        one.last = transform;
        style(one.node, { transform: transform });
      }
      const opacity = !one.el.paused && Date.now() - one.shownAt > 4000 ? "0.45" : "1";
      if (one.opacity !== opacity) {
        one.opacity = opacity;
        style(one.node, { opacity: opacity });
      }
    }
  };
  const clear = () => {
    buttons.forEach((one) => one.node.remove());
    buttons.clear();
    if (root) root.remove();
  };
  let isOn = false;
  const look = () => {
    if (document.hidden) return;
    for (const el of document.querySelectorAll("video, audio")) media.add(el);
    if (!media.size) return;
    try {
      isOn = host.areMediaButtonsOn(opdToken) === true;
    } catch (e) {
      isOn = false;
    }
    if (!isOn || document.fullscreenElement || !document.documentElement) return clear();
    const wanted = [];
    media.forEach((el) => {
      if (!el.isConnected) media.delete(el);
      else if (wanted.length < MOST && wantsButton(el)) wanted.push(el);
    });
    buttons.forEach((one, el) => {
      if (one.isHeld || wanted.includes(el)) return;
      one.node.remove();
      buttons.delete(el);
    });
    if (!wanted.length) {
      if (root && !buttons.size) root.remove();
      return;
    }
    if (!root) makeRoot();
    if (!root.isConnected || root.nextSibling) document.documentElement.appendChild(root);
    for (const el of wanted) {
      if (!buttons.has(el)) buttons.set(el, makeButton(el));
      const one = buttons.get(el);
      const pinned = isPinned(el);
      if (one.isPinned !== pinned) {
        one.isPinned = pinned;
        style(one.node, { position: pinned ? "fixed" : "absolute" });
      }
    }
    place();
  };
  const safely = (work) => () => {
    try {
      work();
    } catch (e) {}
  };
  setInterval(safely(look), LOOK_AGAIN_MS);
  let isWaiting = false;
  const follow = () => {
    if (isWaiting || !buttons.size) return;
    isWaiting = true;
    requestAnimationFrame(() => {
      isWaiting = false;
      safely(place)();
    });
  };
  window.addEventListener("scroll", follow, { capture: true, passive: true });
  window.addEventListener("resize", follow, { passive: true });
  document.addEventListener("fullscreenchange", safely(look), true);

  const open = (one) => {
    const el = one.el;
    const address = addressOf(el);
    const seconds = Number.isFinite(el.duration) ? el.duration : 0;
    host.onMediaButton(opdToken, /^https?:/i.test(address) ? address.slice(0, 4096) : "", seconds);
  };
  // The page must not take a tap on the button for one on its player.
  let held = null;
  const onPointer = (e) => {
    if (!root || e.target !== root) return;
    e.stopImmediatePropagation();
    if (e.cancelable && /^(?:click|dblclick|contextmenu|mouse)/.test(e.type)) e.preventDefault();
    if (!e.isTrusted) return;
    if (e.type === "pointerdown") {
      const one = Array.from(buttons.values()).find((b) => e.clientX >= b.x - 2 && e.clientX <= b.x + SIZE + 2 && e.clientY >= b.y - 2 && e.clientY <= b.y + SIZE + 2);
      if (!one) return;
      held = { one: one, id: e.pointerId, x: e.clientX, y: e.clientY, dx: one.dx, dy: one.dy, isMoved: false };
      one.isHeld = true;
      one.shownAt = Date.now();
      try {
        one.node.setPointerCapture(e.pointerId);
      } catch (err) {}
      place();
    } else if (held && e.pointerId === held.id) {
      const one = held.one;
      const byX = e.clientX - held.x;
      const byY = e.clientY - held.y;
      if (e.type === "pointermove") {
        if (!held.isMoved && Math.hypot(byX, byY) < 10) return;
        held.isMoved = true;
        one.dx = held.dx + byX;
        one.dy = held.dy + byY;
        place();
      } else if (e.type === "pointerup" || e.type === "pointercancel") {
        const wasTap = e.type === "pointerup" && !held.isMoved;
        one.isHeld = false;
        held = null;
        if (wasTap) safely(() => open(one))();
      }
    }
  };
  ["pointerdown", "pointermove", "pointerup", "pointercancel", "pointerover", "pointerout", "mousedown", "mouseup", "click", "dblclick", "contextmenu"].forEach((t) =>
    window.addEventListener(t, onPointer, true)
  );
  // Passive, or every scroll of the page would wait for this.
  ["touchstart", "touchmove", "touchend", "touchcancel"].forEach((t) => window.addEventListener(t, onPointer, { capture: true, passive: true }));
})();
