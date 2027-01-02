(function() {
    'use strict';
    // Taken before any page script runs: a page can replace window.OPDHost later, but not this copy.
    // Getter fills in the token; calls that change app state are refused without it.
    var opdBridge = window.OPDHost;
    var opdToken = '__OPD_BRIDGE_TOKEN__';

    function isShieldActive() {
        try {
            if (window.OPDHost && typeof window.OPDHost.isShieldActiveForPage === 'function') {
                return !!window.OPDHost.isShieldActiveForPage(location.href);
            }
        } catch (_) {}
        return false;
    }

    function isPopupBlockerActive() {
        try {
            if (window.OPDHost && typeof window.OPDHost.isPopupBlockerActiveForPage === 'function') {
                return !!window.OPDHost.isPopupBlockerActiveForPage(location.href);
            }
        } catch (_) {}
        return false;
    }

    function isTrustedSite() {
        try {
            if (window.OPDHost && typeof window.OPDHost.isTrustedPopupHost === 'function') {
                return !!window.OPDHost.isTrustedPopupHost(location.href);
            }
        } catch (_) {}
        return false;
    }

    function isTrustedUrlHost(rawUrl) {
        try {
            if (window.OPDHost && typeof window.OPDHost.isTrustedPopupHost === 'function') {
                return !!window.OPDHost.isTrustedPopupHost(rawUrl);
            }
        } catch (_) {}
        return false;
    }

    // The user tapped "Allow once" on the blocked-popup pill for this tab.
    function isPopupAllowanceActive() {
        try {
            if (window.OPDHost && typeof window.OPDHost.isPopupAllowanceActive === 'function') {
                return !!window.OPDHost.isPopupAllowanceActive(location.href);
            }
        } catch (_) {}
        return false;
    }

    // Counted only: ad popups and script popups nobody asked for.
    function notifyPopupBlocked() {
        try {
            if (opdBridge && typeof opdBridge.reportBlockedPopup === 'function') {
                opdBridge.reportBlockedPopup(opdToken);
            }
        } catch (_) {}
    }

    // Counted and offered back to the user ("Popup blocked · Allow once"), for blocks that followed a real tap.
    function offerBlockedOpen(rawUrl, kind) {
        try {
            if (opdBridge && typeof opdBridge.reportUserPopupBlocked === 'function') {
                opdBridge.reportUserPopupBlocked(opdToken, String(rawUrl || ''), String(kind || 'popup'));
                return;
            }
        } catch (_) {}
        notifyPopupBlocked();
    }

    // Tells the app this popup passed the checks below, so the new tab is not second-guessed.
    function notePopupApproved(rawUrl) {
        try {
            if (opdBridge && typeof opdBridge.notePopupApproved === 'function') {
                opdBridge.notePopupApproved(opdToken, String(rawUrl || ''));
            }
        } catch (_) {}
    }

    if (window.__opdUblockDefuserActive) {
        if (window.__opdSyncProtectionState) window.__opdSyncProtectionState();
        return;
    }

    if (!isShieldActive() && !isPopupBlockerActive()) {
        return;
    }

    window.__opdUblockDefuserActive = true;

    const ACTIVATION_WINDOW_MS = 5000;
    const LATE_POPUP_OFFER_MS = 20000;
    const TAB_UNDER_WINDOW_MS = 2000;
    // An invisible layer needs at least this much evidence before a popup it triggers is refused.
    const TRAP_SCORE_SOFT = 3;
    // At this level an invisible cross-site link is switched off before the tap lands on it.
    const TRAP_SCORE_HARD = 5;

    const noopFunc = function() {};
    const adHostPattern = /(^|\.)(popads\.net|popcash\.net|propellerads\.com|propellerclick\.com|clickadu\.com|adsterra\.com|adsterratools\.com|exoclick\.com|hilltopads\.net|adcash\.com|monetag\.com|yuhuads\.com|trafficjunky\.com|trafficjunky\.net|juicyads\.com|bet365\.com|1xbet\.com|mostbet\.com|melbet\.com|onclickads\.net|onclkds\.com|galaksion\.com|evadav\.com|richads\.com|pushground\.com|rollerads\.com|admaven\.com|ad-maven\.com|realsrv\.com|tsyndicate\.com|adspyglass\.com|clickaine\.com|popunder\.net|popmyads\.com|rtmark\.net|alwingulla\.com|doubleclick\.net|googlesyndication\.com|googleadservices\.com|taboola\.com|outbrain\.com|mgid\.com|revcontent\.com|criteo\.com|adnxs\.com|pubmatic\.com|rubiconproject\.com|openx\.net)$/i;
    const popunderQueryPattern = /[?&](popunder|zoneid|clicktag|adunit|banner_id)=/i;
    const popunderPathPattern = /\/(popunder|popads|adserver|pagead)\b/i;
    const hijackHandlerPattern = /(popunder|popads|propeller|clickadu|adsterra|exoclick|hilltopads|monetag|adcash|trafficjunky|juicyads)/i;
    const clickLikeEventTypes = /^(click|mousedown|mouseup|pointerdown|pointerup|touchstart|touchend|contextmenu|auxclick)$/i;
    const earlyGestureEventTypes = /^(mousedown|mouseup|pointerdown|pointerup|touchstart|touchend)$/i;

    let isTopFrame = true;
    try { isTopFrame = window.top === window; } catch (_) { isTopFrame = false; }

    const ccSlds = new Set(['co', 'com', 'org', 'net', 'edu', 'gov', 'ac', 'ne', 'or', 'go', 'mil', 'nom']);
    const multiTenantRoots = new Set([
        'github.io', 'pages.dev', 'vercel.app', 'netlify.app', 'herokuapp.com',
        'blogspot.com', 'wordpress.com', 'cloudfront.net', 'amazonaws.com',
        'workers.dev', 'appspot.com', 'firebaseapp.com', 'web.app',
        'azurewebsites.net', 'glitch.me', 'repl.co'
    ]);

    function getRegistrableBase(hostname) {
        const clean = String(hostname || '').toLowerCase().replace(/^www\./, '');
        if (!clean) return '';
        const parts = clean.split('.').filter(Boolean);
        if (parts.length <= 2) return clean;
        const lastTwo = parts[parts.length - 2] + '.' + parts[parts.length - 1];
        const sld = parts[parts.length - 2];
        const tld = parts[parts.length - 1];
        if ((multiTenantRoots.has(lastTwo) || (tld.length === 2 && ccSlds.has(sld))) && parts.length >= 3) {
            return parts.slice(-3).join('.');
        }
        return lastTwo;
    }

    function parseUrl(raw) {
        if (raw == null) return null;
        try {
            return new URL(String(raw).trim(), location.href);
        } catch (_) {
            return null;
        }
    }

    function isHttpUrl(u) {
        return !!u && (u.protocol === 'http:' || u.protocol === 'https:');
    }

    function isSameSiteHost(a, b) {
        const baseA = getRegistrableBase(a);
        return !!baseA && baseA === getRegistrableBase(b);
    }

    function isSameDocumentUrl(u) {
        return !!u && u.origin === location.origin && u.pathname === location.pathname && u.search === location.search;
    }

    function isCrossSiteUrl(u) {
        return isHttpUrl(u) && !isSameSiteHost(u.hostname, location.hostname) && !isTrustedUrlHost(u.href);
    }

    const adVerdictCache = new Map();

    // Ad, tracker and popunder destinations: curated domain lists plus unmistakable popunder markers.
    // Generic URL words (redirect_url, ad_id, /ads/) are deliberately not used: sign-in and
    // download pages carry them too.
    function isAdLikeUrl(rawUrl) {
        const u = typeof rawUrl === 'object' && rawUrl && rawUrl.href ? rawUrl : parseUrl(rawUrl);
        if (!isHttpUrl(u)) return false;
        const key = u.href;
        if (adVerdictCache.has(key)) return adVerdictCache.get(key);
        let verdict = false;
        if (adHostPattern.test(u.hostname)) {
            verdict = true;
        } else if (!isSameSiteHost(u.hostname, location.hostname) &&
            (popunderQueryPattern.test(u.search) || popunderPathPattern.test(u.pathname))) {
            verdict = true;
        } else {
            try {
                if (window.OPDHost && typeof window.OPDHost.isBlockedAdOrPopupUrl === 'function') {
                    verdict = !!window.OPDHost.isBlockedAdOrPopupUrl(u.href, location.href);
                }
            } catch (_) {}
        }
        if (adVerdictCache.size > 400) adVerdictCache.clear();
        adVerdictCache.set(key, verdict);
        return verdict;
    }

    // Frames the filter lists block are empty, so they are hidden as well.
    function isBlockedFrame(src) {
        const u = parseUrl(src);
        try {
            return isHttpUrl(u) && !!window.OPDHost.isBlockedFrameUrl(u.href, location.href);
        } catch (_) {
            return false;
        }
    }

    function viewportSize() {
        const de = document.documentElement;
        return {
            w: Math.max(window.innerWidth || (de && de.clientWidth) || 1, 1),
            h: Math.max(window.innerHeight || (de && de.clientHeight) || 1, 1)
        };
    }

    // ---- What did the user actually tap? -------------------------------------------------------

    const CONTROL_SELECTOR = [
        'button', 'input', 'select', 'textarea', 'label', 'option', 'summary', 'video', 'audio',
        '[role="button"]', '[role="checkbox"]', '[role="radio"]', '[role="switch"]', '[role="tab"]',
        '[role="menuitem"]', '[role="menuitemcheckbox"]', '[role="menuitemradio"]', '[role="option"]',
        '[role="slider"]', '[role="spinbutton"]', '[role="combobox"]', '[role="textbox"]',
        '[role="searchbox"]', '[role="link"]', '[role="treeitem"]', '[role="gridcell"]',
        '[contenteditable=""]', '[contenteditable="true"]', 'mdm-video-button', '#__opd_video_pill_host'
    ].join(',');
    const CUSTOM_CONTROL_TAG = /(button|control|player|toggle|slider|checkbox|captcha)/;
    const MEDIA_TAGS = { video: 1, audio: 1, iframe: 1, canvas: 1, embed: 1, object: 1 };

    const clickListenerTargets = new WeakSet();
    const lateNodes = new WeakSet();
    let domReady = document.readyState !== 'loading';

    // Real form controls, ARIA widgets, captcha boxes and player buttons: never treated as traps.
    function closestControl(el) {
        try {
            if (!el || el.nodeType !== 1) return null;
            const direct = el.closest(CONTROL_SELECTOR);
            if (direct) return direct;
            for (let n = el, i = 0; n && n.nodeType === 1 && i < 8; n = n.parentElement, i++) {
                const tag = n.tagName.toLowerCase();
                if (tag.indexOf('-') > 0 && CUSTOM_CONTROL_TAG.test(tag)) return n;
            }
        } catch (_) {}
        return null;
    }

    function colorAlpha(color) {
        const c = String(color || '').replace(/\s+/g, '').toLowerCase();
        if (!c || c === 'transparent') return 0;
        const m = c.match(/^rgba?\(([^)]*)\)$/);
        if (!m) return 1;
        const parts = m[1].split(/[,/]/);
        if (parts.length < 4) return 1;
        const a = parseFloat(parts[3]);
        if (isNaN(a)) return 1;
        return parts[3].indexOf('%') > 0 ? a / 100 : a;
    }

    function paintsSomething(style) {
        if (!style) return false;
        if (style.backgroundImage && style.backgroundImage !== 'none') return true;
        if (colorAlpha(style.backgroundColor) > 0.05) return true;
        if (style.boxShadow && style.boxShadow !== 'none') return true;
        const borderWidth = (parseFloat(style.borderTopWidth) || 0) + (parseFloat(style.borderRightWidth) || 0) +
            (parseFloat(style.borderBottomWidth) || 0) + (parseFloat(style.borderLeftWidth) || 0);
        if (borderWidth > 0 && colorAlpha(style.borderTopColor) > 0.05) return true;
        return false;
    }

    function pseudoPaints(el, which) {
        try {
            const ps = window.getComputedStyle(el, which);
            const content = ps && ps.content;
            if (!content || content === 'none' || content === 'normal') return false;
            if (content !== '""' && content !== "''") return true;
            return paintsSomething(ps);
        } catch (_) {
            return false;
        }
    }

    function effectiveOpacity(el) {
        let opacity = 1;
        for (let n = el, i = 0; n && n.nodeType === 1 && i < 16; n = n.parentElement, i++) {
            const v = parseFloat(window.getComputedStyle(n).opacity);
            if (!isNaN(v)) opacity *= v;
            if (opacity < 0.1) break;
        }
        return opacity;
    }

    // Nothing the user could see: fully transparent, or no background, border, text, picture or icon.
    function isInvisibleLayer(el, style) {
        if (effectiveOpacity(el) < 0.1) return true;
        if (paintsSomething(style)) return false;
        const textShows = parseFloat(style.fontSize) > 0 && colorAlpha(style.color) > 0.05;
        if (textShows && (el.innerText || '').trim().length > 0) return false;
        try {
            const media = el.querySelectorAll('img,svg,canvas,video,audio,picture,iframe,object,embed,input,button,select,textarea');
            for (let i = 0; i < media.length && i < 8; i++) {
                const r = media[i].getBoundingClientRect();
                if (r.width >= 12 && r.height >= 12) return false;
            }
        } catch (_) {}
        if (pseudoPaints(el, '::before') || pseudoPaints(el, '::after')) return false;
        const kids = el.children || [];
        for (let i = 0; i < kids.length && i < 12; i++) {
            try {
                if (paintsSomething(window.getComputedStyle(kids[i]))) return false;
            } catch (_) {}
        }
        return true;
    }

    function overlapArea(a, b) {
        const w = Math.min(a.right, b.right) - Math.max(a.left, b.left);
        const h = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
        return w > 0 && h > 0 ? w * h : 0;
    }

    // Share of the biggest video, player frame or canvas this rectangle sits on.
    function mediaCoverage(rect) {
        let best = 0;
        try {
            const media = document.querySelectorAll('video, iframe, canvas');
            for (let i = 0; i < media.length && i < 12; i++) {
                const mr = media[i].getBoundingClientRect();
                if (mr.width < 160 || mr.height < 90) continue;
                const share = overlapArea(rect, mr) / (mr.width * mr.height);
                if (share > best) best = share;
            }
        } catch (_) {}
        return best;
    }

    function isLateNode(el) {
        for (let n = el, i = 0; n && i < 4; n = n.parentElement, i++) {
            if (lateNodes.has(n)) return true;
        }
        return false;
    }

    // The first real element under the layer at the tap point (or the layer's centre).
    function contentBeneath(el, x, y) {
        if (typeof document.elementsFromPoint !== 'function') return null;
        let px = x;
        let py = y;
        if (!(px >= 0 && py >= 0)) {
            const r = el.getBoundingClientRect();
            const vp = viewportSize();
            px = (Math.max(r.left, 0) + Math.min(r.right, vp.w)) / 2;
            py = (Math.max(r.top, 0) + Math.min(r.bottom, vp.h)) / 2;
        }
        const stack = document.elementsFromPoint(px, py) || [];
        for (let i = 0; i < stack.length; i++) {
            const node = stack[i];
            if (node === el || el.contains(node) || node.contains(el)) continue;
            if (node === document.body || node === document.documentElement) continue;
            const parent = el.parentElement;
            let related = false;
            if (parent && parent !== document.body && parent !== document.documentElement && parent.contains(node)) {
                const pr = parent.getBoundingClientRect();
                const er = el.getBoundingClientRect();
                related = pr.width * pr.height <= er.width * er.height * 1.6;
            }
            return { node: node, related: related };
        }
        return null;
    }

    // How strongly an element looks like an invisible click-hijacking layer. 0 when any required
    // trait is missing (positioned, big, invisible, sitting on top of other content).
    function trapScore(el, x, y) {
        try {
            if (!el || el.nodeType !== 1) return 0;
            const tag = el.tagName.toLowerCase();
            if (tag === 'html' || tag === 'body' || MEDIA_TAGS[tag]) return 0;
            if (closestControl(el)) return 0;
            const style = window.getComputedStyle(el);
            if (!style || style.pointerEvents === 'none' || style.display === 'none' || style.visibility === 'hidden') return 0;
            const pos = style.position;
            if (pos !== 'fixed' && pos !== 'absolute') return 0;
            const rect = el.getBoundingClientRect();
            const vp = viewportSize();
            const visibleArea = overlapArea(rect, { left: 0, top: 0, right: vp.w, bottom: vp.h });
            const coverage = visibleArea / (vp.w * vp.h);
            const mediaCover = mediaCoverage(rect);
            if (coverage < 0.35 && mediaCover < 0.8) return 0;
            if (!isInvisibleLayer(el, style)) return 0;
            const beneath = contentBeneath(el, x, y);
            if (!beneath) return 0;

            let score = 0;
            if (coverage >= 0.6) score++;
            if (coverage >= 0.9) score++;
            if (mediaCover >= 0.8) score++;
            if (pos === 'fixed') score++;
            const z = parseInt(style.zIndex, 10);
            if (!isNaN(z) && z >= 100) score++;
            if (!isNaN(z) && z >= 100000) score++;
            if (isLateNode(el)) score++;
            const parent = el.parentElement;
            if (!parent || parent === document.body || parent === document.documentElement) score++;
            if (tag === 'a') {
                const u = parseUrl(el.getAttribute('href') != null ? el.href : '');
                if (isHttpUrl(u) && !isSameDocumentUrl(u)) {
                    if (isCrossSiteUrl(u)) score += 2;
                    if (isAdLikeUrl(u)) score += 3;
                }
                if ((el.getAttribute('target') || '').toLowerCase() === '_blank') score++;
            }
            const inline = (el.getAttribute('onclick') || '') + (el.getAttribute('onmousedown') || '') + (el.getAttribute('ontouchstart') || '');
            if (inline && hijackHandlerPattern.test(inline)) score += 3;
            // A link laid over its own card (thumbnail, title) is a normal "whole card is clickable" pattern.
            const beneathTag = beneath.node.tagName ? beneath.node.tagName.toLowerCase() : '';
            if (beneath.related && !MEDIA_TAGS[beneathTag]) score -= 2;
            return score;
        } catch (_) {
            return 0;
        }
    }

    // Only cross-site links and known hijack handlers are switched off before the tap lands.
    function isHardTrap(el, score) {
        if (!el || score < TRAP_SCORE_HARD) return false;
        if (el.tagName && el.tagName.toLowerCase() === 'a') {
            const u = parseUrl(el.href);
            return isHttpUrl(u) && !isSameDocumentUrl(u) && isCrossSiteUrl(u);
        }
        const inline = (el.getAttribute('onclick') || '') + (el.getAttribute('onmousedown') || '') + (el.getAttribute('ontouchstart') || '');
        return !!inline && hijackHandlerPattern.test(inline);
    }

    function looksInteractive(el) {
        let bodyPointer = false;
        try { bodyPointer = window.getComputedStyle(document.body).cursor === 'pointer'; } catch (_) {}
        for (let n = el, i = 0; n && n.nodeType === 1 && n !== document.body && n !== document.documentElement && i < 8; n = n.parentElement, i++) {
            if (clickListenerTargets.has(n)) return true;
            if (typeof n.onclick === 'function') return true;
            if (n.hasAttribute('onclick') || n.hasAttribute('data-href') || n.hasAttribute('data-url') || n.hasAttribute('data-link')) return true;
            const tabIndex = n.getAttribute('tabindex');
            if (tabIndex !== null && parseInt(tabIndex, 10) >= 0) return true;
            if (!bodyPointer && i < 5) {
                try {
                    if (window.getComputedStyle(n).cursor === 'pointer') return true;
                } catch (_) {}
            }
        }
        return false;
    }

    // kind: 'control' (something meant to be tapped), 'content' (plain text or picture),
    // 'trap' (an invisible layer over other content).
    function classifyTap(rawTarget, x, y) {
        const meta = { kind: 'content', target: null, trapEl: null, trapScore: 0, anchorEl: null, anchorHref: '' };
        const el = rawTarget && rawTarget.nodeType === 1 ? rawTarget : (rawTarget && rawTarget.parentElement);
        if (!el) return meta;
        meta.target = el;
        if (closestControl(el)) {
            meta.kind = 'control';
            return meta;
        }
        let best = 0;
        let bestEl = null;
        for (let n = el, i = 0; n && n.nodeType === 1 && n !== document.body && n !== document.documentElement && i < 8; n = n.parentElement, i++) {
            const s = trapScore(n, x, y);
            if (s > best) {
                best = s;
                bestEl = n;
            }
        }
        const anchor = el.closest ? el.closest('a[href]') : null;
        if (anchor) {
            meta.anchorEl = anchor;
            meta.anchorHref = anchor.href || '';
        }
        if (best >= TRAP_SCORE_SOFT) {
            meta.kind = 'trap';
            meta.trapEl = bestEl;
            meta.trapScore = best;
            return meta;
        }
        if (anchor || looksInteractive(el)) meta.kind = 'control';
        return meta;
    }

    let gesture = {
        time: 0, kind: 'none', target: null, trapEl: null, trapScore: 0, anchorEl: null, anchorHref: '',
        x: -1, y: -1, fromPointer: false, clickTarget: null, forwarded: false,
        approvedUrls: [], openedPopupAt: 0
    };
    let lastControlTapAt = 0;

    function startGesture(meta, x, y, fromPointer) {
        gesture = {
            time: Date.now(), kind: meta.kind, target: meta.target, trapEl: meta.trapEl, trapScore: meta.trapScore,
            anchorEl: meta.anchorEl, anchorHref: meta.anchorHref, x: x, y: y, fromPointer: fromPointer,
            clickTarget: null, forwarded: false, approvedUrls: [], openedPopupAt: 0
        };
        if (meta.kind === 'control') lastControlTapAt = gesture.time;
    }

    function adoptTapMeta(meta) {
        gesture.kind = meta.kind;
        gesture.target = meta.target;
        gesture.trapEl = meta.trapEl;
        gesture.trapScore = meta.trapScore;
        gesture.anchorEl = meta.anchorEl;
        gesture.anchorHref = meta.anchorHref;
        if (meta.kind === 'control') lastControlTapAt = Date.now();
    }

    // The user's tap still allows a popup: Chromium's own rule (transient activation, about 5 s,
    // used up by the first popup it opens).
    function currentGestureKind() {
        const fresh = gesture.time > 0 && Date.now() - gesture.time <= ACTIVATION_WINDOW_MS;
        let uaActive = null;
        try {
            if (navigator.userActivation) uaActive = !!navigator.userActivation.isActive;
        } catch (_) {}
        if (fresh && uaActive !== false) return gesture.kind;
        if (!fresh && uaActive === true) return 'frame';
        return 'none';
    }

    function eventPoint(ev) {
        try {
            const t = (ev.touches && ev.touches[0]) || (ev.changedTouches && ev.changedTouches[0]);
            if (t) return { x: t.clientX, y: t.clientY };
            if (typeof ev.clientX === 'number') return { x: ev.clientX, y: ev.clientY };
        } catch (_) {}
        return { x: -1, y: -1 };
    }

    function eventTarget(ev) {
        try {
            const path = ev.composedPath && ev.composedPath();
            if (path && path.length && path[0] && path[0].nodeType === 1) return path[0];
        } catch (_) {}
        return ev.target;
    }

    function blockerEngaged() {
        return isPopupBlockerActive() && !isTrustedSite() && !isPopupAllowanceActive();
    }

    function neutralizeTrap(el) {
        try {
            if (!el || el.nodeType !== 1 || el === document.body || el === document.documentElement) return;
            el.style.setProperty('pointer-events', 'none', 'important');
            el.setAttribute('data-opd-trap', '1');
        } catch (_) {}
    }

    // Re-delivers a tap that an invisible layer swallowed to the real element underneath it.
    function forwardTap(x, y) {
        try {
            if (!(x >= 0 && y >= 0)) return;
            let under = null;
            for (let attempt = 0; attempt < 4; attempt++) {
                under = document.elementFromPoint(x, y);
                if (!under || under === document.body || under === document.documentElement) return;
                if (closestControl(under)) break;
                let stacked = null;
                for (let n = under, i = 0; n && n !== document.body && i < 6; n = n.parentElement, i++) {
                    if (trapScore(n, x, y) >= TRAP_SCORE_SOFT) {
                        stacked = n;
                        break;
                    }
                }
                if (!stacked) break;
                neutralizeTrap(stacked);
            }
            if (!under || under === document.body || under === document.documentElement) return;
            const meta = classifyTap(under, x, y);
            if (meta.kind === 'trap') meta.kind = 'content';
            adoptTapMeta(meta);
            gesture.trapEl = null;
            gesture.clickTarget = under;
            const control = closestControl(under) || (under.closest ? under.closest('a[href]') : null);
            const controlTag = control ? control.tagName.toLowerCase() : '';
            if (control && typeof control.click === 'function' && controlTag !== 'video' && controlTag !== 'audio') {
                if (/^(input|textarea|select)$/.test(controlTag) || control.isContentEditable) {
                    try { control.focus(); } catch (_) {}
                }
                control.click();
            } else {
                under.dispatchEvent(new MouseEvent('click', {
                    bubbles: true, cancelable: true, composed: true, view: window,
                    clientX: x, clientY: y, button: 0
                }));
            }
        } catch (_) {}
    }

    // After a trap's popup or redirect was refused: switch the layer off and make sure the tap
    // still reaches what the user was aiming at.
    function releaseTrapTap() {
        const trap = gesture.trapEl;
        if (!trap) return;
        neutralizeTrap(trap);
        if (gesture.forwarded) return;
        const clicked = gesture.clickTarget;
        if (clicked && trap.contains(clicked)) {
            gesture.forwarded = true;
            const x = gesture.x;
            const y = gesture.y;
            setTimeout(function() { forwardTap(x, y); }, 0);
        }
        // Before the click: the layer no longer takes pointer events, so the browser itself
        // delivers the coming click to the element underneath.
    }

    function onGestureStart(ev) {
        if (!ev || !ev.isTrusted) return;
        const now = Date.now();
        // pointerdown, touchstart and mousedown of one tap are a single gesture.
        if (ev.type !== 'pointerdown' && gesture.fromPointer && now - gesture.time < 800) return;
        if (!isShieldActive()) return;
        const pt = eventPoint(ev);
        const meta = classifyTap(eventTarget(ev), pt.x, pt.y);
        startGesture(meta, pt.x, pt.y, ev.type === 'pointerdown');
        if (meta.kind === 'trap' && isHardTrap(meta.trapEl, meta.trapScore) && blockerEngaged()) {
            neutralizeTrap(meta.trapEl);
        }
    }

    function onKeyGesture(ev) {
        if (!ev || !ev.isTrusted) return;
        if (ev.key === 'Escape' || ev.key === 'Tab' || ev.key === 'Shift' || ev.key === 'Control' || ev.key === 'Alt' || ev.key === 'Meta') return;
        const focused = document.activeElement;
        const meta = classifyTap(focused && focused !== document.body ? focused : null, -1, -1);
        if (meta.kind === 'trap') meta.kind = 'content';
        if (focused && focused !== document.body && focused !== document.documentElement) meta.kind = 'control';
        startGesture(meta, -1, -1, false);
    }

    function targetOpensNewWindow(rawTarget) {
        const t = String(rawTarget || '').trim();
        const lower = t.toLowerCase();
        if (!t || lower === '_self' || lower === '_parent' || lower === '_top') return false;
        if (lower === '_blank') return true;
        try {
            if (window.frames && window.frames[t]) return false;
        } catch (_) {}
        try {
            const escaped = window.CSS && CSS.escape ? CSS.escape(t) : t.replace(/"/g, '\\"');
            if (document.querySelector('iframe[name="' + escaped + '"], frame[name="' + escaped + '"]')) return false;
        } catch (_) {}
        return true;
    }

    function isRootTarget(t) {
        return t === window || t === document || t === document.documentElement || t === document.body;
    }

    // The function that called window.open lives in a script from another site.
    function callerIsThirdPartyScript() {
        try {
            const stack = String(new Error().stack || '').split('\n');
            for (let i = 1; i < stack.length; i++) {
                const m = stack[i].match(/(https?:\/\/[^\s)]+?):\d+:\d+/);
                if (!m) continue;
                const u = parseUrl(m[1]);
                if (!isHttpUrl(u)) continue;
                return !isSameSiteHost(u.hostname, location.hostname);
            }
        } catch (_) {}
        return false;
    }

    function allowVerdict() {
        return { allow: true, offer: false, trap: false };
    }

    function blockVerdict(offer, trap) {
        return { allow: false, offer: !!offer, trap: !!trap };
    }

    // Decides whether a new window may open. via: 'open' (window.open), 'anchor' (a real tap on a link),
    // 'anchor-script' (a script clicking a link), 'form' (a form posting into a new window).
    function judgeNewWindow(rawUrl, via) {
        const url = String(rawUrl == null ? '' : rawUrl).trim();
        const lower = url.toLowerCase();
        if (lower.startsWith('javascript:')) return blockVerdict(false, false);
        const allowance = isPopupAllowanceActive();
        const u = url === '' ? null : parseUrl(url);
        const isBlank = url === '' || lower === 'about:blank' || lower.startsWith('about:blank#') || lower.startsWith('about:blank?');
        const kind = currentGestureKind();

        if (!allowance && isHttpUrl(u) && isAdLikeUrl(u)) {
            // A visible control the user chose: let them overrule the list. Anything else stays quiet.
            return blockVerdict(kind === 'control', kind === 'trap');
        }
        if (allowance || !isPopupBlockerActive()) return allowVerdict();
        if (kind === 'none') {
            // Too long after any tap (Chromium refuses these as well). Offer it only when the user
            // recently pressed something real, e.g. a "Download in 10 s" button.
            const recentControl = lastControlTapAt > 0 && Date.now() - lastControlTapAt <= LATE_POPUP_OFFER_MS;
            return blockVerdict(recentControl && via !== 'anchor', false);
        }
        if (isTrustedSite()) return allowVerdict();
        if (kind === 'trap') return blockVerdict(true, true);

        const crossSite = isHttpUrl(u) && isCrossSiteUrl(u);
        if (via !== 'anchor') {
            const ev = window.event;
            if (ev && ev.isTrusted && isRootTarget(ev.currentTarget) && (crossSite || isBlank)) {
                // Page-wide click handlers that open other sites are the popunder pattern; capture-phase
                // and press-down handlers, or ones from third-party scripts, never belong to a button.
                const earlyHandler = ev.eventPhase === 1 || earlyGestureEventTypes.test(ev.type || '');
                if (earlyHandler || callerIsThirdPartyScript()) return blockVerdict(true, false);
            }
            if (kind === 'content' && (crossSite || isBlank)) return blockVerdict(true, false);
            if (kind === 'control' && crossSite && gesture.anchorHref) {
                // The tapped link points somewhere else entirely: the script swapped the destination.
                const au = parseUrl(gesture.anchorHref);
                if (isHttpUrl(au) && !isSameDocumentUrl(au) && !isSameSiteHost(au.hostname, u.hostname) &&
                    !isSameSiteHost(au.hostname, location.hostname)) {
                    return blockVerdict(true, false);
                }
            }
        }
        return allowVerdict();
    }

    function resolvedHref(rawUrl) {
        const raw = String(rawUrl == null ? '' : rawUrl).trim();
        if (raw === '') return '';
        const u = parseUrl(raw);
        return u ? u.href : raw;
    }

    function wasApprovedInGesture(href) {
        return !!href && gesture.approvedUrls.indexOf(href) !== -1 && Date.now() - gesture.time <= ACTIVATION_WINDOW_MS;
    }

    function markNewWindowApproved(rawUrl) {
        const href = resolvedHref(rawUrl);
        gesture.openedPopupAt = Date.now();
        if (gesture.approvedUrls.indexOf(href) === -1) gesture.approvedUrls.push(href);
        notePopupApproved(href);
    }

    function reportRefused(verdict, rawUrl, kind) {
        if (verdict.offer) {
            offerBlockedOpen(resolvedHref(rawUrl), kind);
        } else {
            notifyPopupBlocked();
        }
        if (gesture.trapEl && (verdict.trap || gesture.kind === 'trap')) releaseTrapTap();
    }

    function onClickCapture(ev) {
        if (!ev) return;
        if (!ev.isTrusted) {
            onSyntheticClick(ev);
            return;
        }
        if (!isShieldActive()) return;
        const now = Date.now();
        const pt = eventPoint(ev);
        const target = eventTarget(ev);
        if (now - gesture.time > 1500 || gesture.clickTarget) {
            // A click with no press recorded first (keyboard activation, accessibility services).
            startGesture(classifyTap(target, pt.x, pt.y), pt.x, pt.y, false);
        } else if (gesture.kind === 'trap' && gesture.trapEl && target && !gesture.trapEl.contains(target)) {
            // The trap was switched off at press time and the click reached the real element.
            const meta = classifyTap(target, pt.x, pt.y);
            if (meta.kind === 'trap') meta.kind = 'content';
            adoptTapMeta(meta);
        } else if (gesture.kind === 'content' && target && target !== gesture.target) {
            // Chromium's touch adjustment moved a tap that landed just beside a button onto the button:
            // the press saw the page around it, the click goes to the control. Judge what was clicked.
            const meta = classifyTap(target, pt.x, pt.y);
            if (meta.kind === 'control') adoptTapMeta(meta);
        }
        gesture.clickTarget = target;
        if (pt.x >= 0) {
            gesture.x = pt.x;
            gesture.y = pt.y;
        }

        // A known hijack layer still got the click (mouse input, or it re-armed itself).
        if (gesture.kind === 'trap' && gesture.trapEl && target && gesture.trapEl.contains(target) &&
            isHardTrap(gesture.trapEl, gesture.trapScore) && blockerEngaged()) {
            ev.preventDefault();
            ev.stopImmediatePropagation();
            notifyPopupBlocked();
            releaseTrapTap();
            return;
        }

        const anchor = target && target.closest ? target.closest('a[href]') : null;
        if (!anchor || anchor.hasAttribute('download')) return;
        const u = parseUrl(anchor.href);
        if (!isHttpUrl(u) || !targetOpensNewWindow(anchor.getAttribute('target'))) return;
        // Same-tab links are judged by the navigation listener below.
        const verdict = judgeNewWindow(u.href, 'anchor');
        if (verdict.allow) {
            markNewWindowApproved(u.href);
            return;
        }
        ev.preventDefault();
        ev.stopImmediatePropagation();
        reportRefused(verdict, u.href, 'popup');
    }

    // A script is clicking this link. Returns true when it would open a window that isn't allowed.
    function refuseScriptedLink(anchor) {
        if (!anchor) return false;
        const u = parseUrl(anchor.href);
        if (!isHttpUrl(u) || !targetOpensNewWindow(anchor.getAttribute('target'))) return false;
        // Browsers ignore the download attribute on links to other sites and open them instead.
        if (anchor.hasAttribute('download') && u.origin === location.origin) return false;
        if (!isShieldActive() || wasApprovedInGesture(u.href)) return false;
        const verdict = judgeNewWindow(u.href, 'anchor-script');
        if (verdict.allow) {
            markNewWindowApproved(u.href);
            return false;
        }
        reportRefused(verdict, u.href, 'popup');
        return true;
    }

    // Scripts that fake a click on a new-window link (a common popunder trick).
    function onSyntheticClick(ev) {
        try {
            const target = eventTarget(ev);
            if (refuseScriptedLink(target && target.closest ? target.closest('a[href]') : null)) {
                ev.preventDefault();
                ev.stopImmediatePropagation();
            }
        } catch (_) {}
    }

    // The click listener on window never sees clicks on links that aren't in the page, or that sit in a
    // shadow root, so those are judged before the click is sent.
    function refuseHiddenLinkClick(el) {
        try {
            if (!el || el.nodeType !== 1 || el.getRootNode() === document) return false;
            return refuseScriptedLink(el.closest('a[href]'));
        } catch (_) {
            return false;
        }
    }

    window.addEventListener('pointerdown', onGestureStart, { capture: true, passive: true });
    window.addEventListener('touchstart', onGestureStart, { capture: true, passive: true });
    window.addEventListener('mousedown', onGestureStart, { capture: true, passive: true });
    window.addEventListener('keydown', onKeyGesture, { capture: true, passive: true });
    window.addEventListener('click', onClickCapture, true);

    // ---- Cosmetic hiding ------------------------------------------------------------------------

    let lastCosmeticInjectMs = 0;
    let cosmeticReinjectCount = 0;
    function ensureCosmeticStyles(fromMutation) {
        if (!isShieldActive()) {
            const existing = document.getElementById('__opd_ad_cosmetic');
            if (existing) existing.remove();
            return;
        }
        if (document.getElementById('__opd_ad_cosmetic')) return;
        const now = Date.now();
        if (fromMutation) {
            if (cosmeticReinjectCount >= 4 || now - lastCosmeticInjectMs < 2000) return;
        }
        lastCosmeticInjectMs = now;
        cosmeticReinjectCount++;
        const styleEl = document.createElement('style');
        styleEl.id = '__opd_ad_cosmetic';
        styleEl.textContent = [
            'ins.adsbygoogle',
            '.adsbygoogle',
            'amp-ad',
            'amp-embed[type="taboola"]',
            'amp-embed[type="outbrain"]',
            '[id^="div-gpt-ad"]',
            '[id^="google_ads_iframe"]',
            '[id^="taboola-"]',
            '.trc_related_container',
            '.OUTBRAIN',
            '[data-ob-template]',
            '[id^="M"][id*="ScriptRoot"]',
            '[data-type="_mgwidget"]',
            '#rcjsload',
            '.rc-wc',
            '[id^="criteo-"]',
            '.criteo_ad',
            'iframe[src*="doubleclick.net"]',
            'iframe[src*="googlesyndication.com"]',
            'iframe[src*="adsterra"]',
            'iframe[src*="popads"]',
            'iframe[src*="exoclick"]',
            'iframe[src*="trafficjunky"]',
            'iframe[src*="juicyads"]',
            'iframe[src*="propeller"]',
            'iframe[src*="hilltopads"]',
            'iframe[src*="clickadu"]',
            'iframe[src*="adcash"]',
            'iframe[src*="adnxs.com"]',
            'iframe[src*="pubmatic.com"]',
            'iframe[src*="rubiconproject.com"]',
            'iframe[src*="criteo."]',
            'iframe[src*="taboola.com"]',
            'iframe[src*="outbrain.com"]',
            'iframe[src*="mgid.com"]',
            'iframe[src*="revcontent.com"]'
        ].join(',') + '{display:none!important;visibility:hidden!important;height:0!important;width:0!important;}' +
            '[data-opd-trap]{pointer-events:none!important;}';
        (document.head || document.documentElement).appendChild(styleEl);
    }

    if (document.head || document.documentElement) {
        ensureCosmeticStyles(false);
    } else {
        document.addEventListener('DOMContentLoaded', function() { ensureCosmeticStyles(false); }, { once: true });
    }

    // ---- window.open ----------------------------------------------------------------------------

    // Stands in for a refused popup so popunder scripts believe they succeeded instead of falling back
    // to redirecting this page. It reports itself closed after a moment, so a sign-in library that
    // was refused by mistake gives up instead of waiting forever.
    function createDecoyWindow() {
        const bornAt = Date.now();
        return new Proxy(self, {
            get: function(target, prop) {
                if (prop === 'closed') return Date.now() - bornAt > 1500;
                if (prop === 'focus' || prop === 'blur' || prop === 'close' || prop === 'postMessage' || prop === 'print') {
                    return noopFunc;
                }
                if (prop === 'document') {
                    return { write: noopFunc, writeln: noopFunc, open: noopFunc, close: noopFunc, body: {} };
                }
                if (prop === 'location') {
                    return { href: 'about:blank', assign: noopFunc, replace: noopFunc, reload: noopFunc };
                }
                try {
                    const r = Reflect.get(target, prop);
                    if (typeof r === 'function') return noopFunc;
                    return r;
                } catch (_) {
                    return undefined;
                }
            },
            set: function() {
                return true;
            }
        });
    }

    const nativeOpen = window.open;
    const proxiedOpen = new Proxy(nativeOpen, {
        apply: function(target, thisArg, args) {
            if (!isShieldActive()) {
                return Reflect.apply(target, thisArg, args);
            }
            const rawUrl = args && args.length > 0 && args[0] != null ? String(args[0]) : '';
            const windowName = args && args.length > 1 && args[1] != null ? String(args[1]) : '';
            if (windowName && !targetOpensNewWindow(windowName)) {
                // Navigates this page or a named frame: the navigation checks cover it.
                if (!isPopupAllowanceActive() && isAdLikeUrl(rawUrl)) {
                    notifyPopupBlocked();
                    return null;
                }
                return Reflect.apply(target, thisArg, args);
            }
            const href = resolvedHref(rawUrl);
            if (!wasApprovedInGesture(href)) {
                const verdict = judgeNewWindow(rawUrl, 'open');
                if (!verdict.allow) {
                    reportRefused(verdict, rawUrl, 'popup');
                    return createDecoyWindow();
                }
            }
            markNewWindowApproved(rawUrl);
            return Reflect.apply(target, thisArg, args);
        }
    });

    try {
        Object.defineProperty(window, 'open', {
            configurable: true,
            writable: true,
            value: proxiedOpen
        });
    } catch (_) {
        window.open = proxiedOpen;
    }

    // ---- Forms posting into a new window ---------------------------------------------------------

    function formRefusal(formEl, submitter) {
        try {
            if (!isShieldActive() || !(formEl instanceof HTMLFormElement)) return null;
            const action = submitter && submitter.hasAttribute && submitter.hasAttribute('formaction')
                ? submitter.formAction
                : (formEl.action || location.href);
            const targetAttr = submitter && submitter.hasAttribute && submitter.hasAttribute('formtarget')
                ? submitter.getAttribute('formtarget')
                : formEl.getAttribute('target');
            // Same-window submissions are navigations; the navigation listener judges those.
            if (!targetOpensNewWindow(targetAttr)) return null;
            const href = resolvedHref(action);
            if (wasApprovedInGesture(href)) return null;
            const verdict = judgeNewWindow(href, 'form');
            if (verdict.allow) {
                markNewWindowApproved(href);
                return null;
            }
            return { verdict: verdict, url: href };
        } catch (_) {
            return null;
        }
    }

    try {
        const origFormSubmit = HTMLFormElement.prototype.submit;
        HTMLFormElement.prototype.submit = new Proxy(origFormSubmit, {
            apply: function(target, thisArg, args) {
                const refusal = formRefusal(thisArg, null);
                if (refusal) {
                    reportRefused(refusal.verdict, refusal.url, 'popup');
                    return undefined;
                }
                return Reflect.apply(target, thisArg, args);
            }
        });
        window.addEventListener('submit', function(ev) {
            const refusal = formRefusal(ev.target, ev.submitter || null);
            if (refusal) {
                ev.preventDefault();
                ev.stopPropagation();
                reportRefused(refusal.verdict, refusal.url, 'popup');
            }
        }, true);
    } catch (_) {}

    function patchChildFrameOpen(iframeEl) {
        try {
            const cw = iframeEl && iframeEl.contentWindow;
            if (cw && cw.open && cw.open !== proxiedOpen) {
                cw.open = proxiedOpen;
            }
        } catch (_) {}
    }

    try {
        const origAppend = Element.prototype.appendChild;
        Element.prototype.appendChild = new Proxy(origAppend, {
            apply: function(target, thisArg, args) {
                const res = Reflect.apply(target, thisArg, args);
                const node = args && args[0];
                if (node && node.tagName && node.tagName.toLowerCase() === 'iframe') {
                    patchChildFrameOpen(node);
                }
                return res;
            }
        });
    } catch (_) {}

    try {
        const origAnchorClick = HTMLAnchorElement.prototype.click;
        HTMLAnchorElement.prototype.click = new Proxy(origAnchorClick, {
            apply: function(target, thisArg, args) {
                try {
                    if (thisArg instanceof HTMLAnchorElement && refuseScriptedLink(thisArg)) return undefined;
                } catch (_) {}
                return Reflect.apply(target, thisArg, args);
            }
        });
        // An element inside a link clicks the link too.
        const origClick = HTMLElement.prototype.click;
        HTMLElement.prototype.click = new Proxy(origClick, {
            apply: function(target, thisArg, args) {
                if (refuseHiddenLinkClick(thisArg)) return undefined;
                return Reflect.apply(target, thisArg, args);
            }
        });
        const origDispatch = EventTarget.prototype.dispatchEvent;
        EventTarget.prototype.dispatchEvent = new Proxy(origDispatch, {
            apply: function(target, thisArg, args) {
                const ev = args[0];
                if (ev && ev.type === 'click' && refuseHiddenLinkClick(thisArg)) return false;
                return Reflect.apply(target, thisArg, args);
            }
        });
    } catch (_) {}

    // ---- Page-wide click handlers ----------------------------------------------------------------

    function wrapAddEventListener(origFn) {
        return new Proxy(origFn, {
            apply: function(target, thisArg, args) {
                try {
                    const type = String(args[0] || '');
                    if (clickLikeEventTypes.test(type)) {
                        if (isRootTarget(thisArg)) {
                            if (isShieldActive()) {
                                const listener = args[1];
                                let handlerText = '';
                                if (typeof listener === 'function') {
                                    handlerText = Function.prototype.toString.call(listener);
                                } else if (listener && typeof listener === 'object' && typeof listener.handleEvent === 'function') {
                                    handlerText = Function.prototype.toString.call(listener.handleEvent);
                                }
                                if (hijackHandlerPattern.test(handlerText)) {
                                    return undefined;
                                }
                            }
                        } else if (thisArg && thisArg.nodeType === 1) {
                            clickListenerTargets.add(thisArg);
                        }
                    }
                } catch (_) {}
                return Reflect.apply(target, thisArg, args);
            }
        });
    }

    try {
        const patchedET = wrapAddEventListener(EventTarget.prototype.addEventListener);
        Object.defineProperty(EventTarget.prototype, 'addEventListener', {
            configurable: false,
            get: function() { return patchedET; },
            set: function(value) {
                if (this === EventTarget.prototype || this == null) return;
                try {
                    Object.defineProperty(this, 'addEventListener', {
                        value: value,
                        writable: true,
                        configurable: true,
                        enumerable: true
                    });
                } catch (_) {}
            }
        });
    } catch (_) {}

    // ---- Navigations of this page ----------------------------------------------------------------

    try {
        if (self.navigation && typeof self.navigation.addEventListener === 'function') {
            self.navigation.addEventListener('navigate', function(ev) {
                try {
                    if (!ev.cancelable || !isShieldActive()) return;
                    if (ev.hashChange || (ev.destination && ev.destination.sameDocument)) return;
                    if (ev.downloadRequest) return;
                    const u = parseUrl(ev.destination && ev.destination.url ? ev.destination.url : '');
                    if (!isHttpUrl(u) || isPopupAllowanceActive()) return;
                    const kind = currentGestureKind();
                    if (isAdLikeUrl(u)) {
                        ev.preventDefault();
                        if (kind === 'control' && ev.userInitiated) {
                            offerBlockedOpen(u.href, 'navigation');
                        } else {
                            notifyPopupBlocked();
                        }
                        if (kind === 'trap') releaseTrapTap();
                        return;
                    }
                    // Frames (sign-in, payment, 3-D Secure, captcha) redirect themselves all the time.
                    if (!isTopFrame || !isPopupBlockerActive() || isTrustedSite()) return;
                    if (!isCrossSiteUrl(u)) return;
                    if (kind === 'trap') {
                        ev.preventDefault();
                        offerBlockedOpen(u.href, 'navigation');
                        releaseTrapTap();
                        return;
                    }
                    // One tap that opened a new tab and now also sends this page elsewhere: a tab-under.
                    // (A page that cancels its own new-tab link and loads the same address here is fine.)
                    if (gesture.openedPopupAt > 0 && Date.now() - gesture.openedPopupAt <= TAB_UNDER_WINDOW_MS &&
                        gesture.approvedUrls.indexOf(u.href) === -1) {
                        ev.preventDefault();
                        offerBlockedOpen(u.href, 'navigation');
                    }
                } catch (_) {}
            });
        }
    } catch (_) {}

    // ---- Sweeps ----------------------------------------------------------------------------------

    function sweepClickjackOverlays(fromMutation) {
        try {
            if (document.hidden) return;
            ensureCosmeticStyles(!!fromMutation);
            if (!isShieldActive()) return;

            if (document.body && document.body.onclick && hijackHandlerPattern.test(String(document.body.onclick))) {
                document.body.onclick = null;
            }
            if (document.onclick && hijackHandlerPattern.test(String(document.onclick))) {
                document.onclick = null;
            }

            const iframes = document.getElementsByTagName('iframe');
            for (let f = 0; f < iframes.length && f < 60; f++) {
                const frame = iframes[f];
                patchChildFrameOpen(frame);
                const src = frame.getAttribute('src') || '';
                if (src && !frame.hasAttribute('data-opd-trap') && (isAdLikeUrl(src) || isBlockedFrame(src))) {
                    // Hidden rather than removed: pages that manage their own DOM break when nodes vanish.
                    frame.style.setProperty('display', 'none', 'important');
                    neutralizeTrap(frame);
                }
            }

            if (!blockerEngaged()) return;
            const anchors = document.querySelectorAll('a[href][target], a[href][style]');
            for (let i = 0; i < anchors.length && i < 200; i++) {
                const a = anchors[i];
                if (a.hasAttribute('data-opd-trap')) continue;
                const pos = window.getComputedStyle(a).position;
                if (pos !== 'fixed' && pos !== 'absolute') continue;
                const score = trapScore(a, -1, -1);
                if (isHardTrap(a, score)) neutralizeTrap(a);
            }
        } catch (_) {}
    }

    let sweepTimer = null;
    function scheduleSweep() {
        if (sweepTimer || document.hidden) return;
        sweepTimer = setTimeout(function() {
            sweepTimer = null;
            sweepClickjackOverlays(true);
        }, 500);
    }

    window.__opdSweepClickjackOverlays = function() { sweepClickjackOverlays(false); };
    window.__opdSyncProtectionState = function() {
        adVerdictCache.clear();
        sweepClickjackOverlays(false);
    };
    sweepClickjackOverlays(false);
    document.addEventListener('DOMContentLoaded', function() {
        domReady = true;
        sweepClickjackOverlays(false);
    }, true);
    window.addEventListener('load', function() { sweepClickjackOverlays(false); }, true);
    setInterval(function() { sweepClickjackOverlays(false); }, 4000);

    if (window.MutationObserver) {
        const startObserver = function() {
            const root = document.documentElement || document;
            if (!root) return;
            new MutationObserver(function(mutations) {
                if (domReady) {
                    for (let i = 0; i < mutations.length; i++) {
                        const added = mutations[i].addedNodes;
                        if (!added) continue;
                        for (let j = 0; j < added.length; j++) {
                            if (added[j].nodeType === 1) lateNodes.add(added[j]);
                        }
                    }
                }
                scheduleSweep();
            }).observe(root, {
                childList: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['style', 'class', 'src', 'href', 'target']
            });
        };
        if (document.documentElement) startObserver();
        else document.addEventListener('DOMContentLoaded', startObserver, { once: true });
    }
})();
