(function() {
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

    function notifyPopupBlocked() {
        try {
            if (window.OPDHost && typeof window.OPDHost.reportBlockedPopup === 'function') {
                window.OPDHost.reportBlockedPopup();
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

    const noopFunc = function() {};
    const blockedDomainPattern = /(^|\.)(popads\.net|popcash\.net|propellerads\.com|propellerclick\.com|clickadu\.com|adsterra\.com|adsterratools\.com|exoclick\.com|hilltopads\.net|adcash\.com|monetag\.com|yuhuads\.com|trafficjunky\.com|trafficjunky\.net|juicyads\.com|bet365\.com|1xbet\.com|mostbet\.com|melbet\.com|onclickads\.net|onclkds\.com|galaksion\.com|evadav\.com|richads\.com|pushground\.com|rollerads\.com|admaven\.com|ad-maven\.com|realsrv\.com|tsyndicate\.com|adspyglass\.com|clickaine\.com|popunder\.net|popmyads\.com|rtmark\.net|alwingulla\.com|doubleclick\.net|googlesyndication\.com|googleadservices\.com|taboola\.com|outbrain\.com|mgid\.com|revcontent\.com|criteo\.com|adnxs\.com|pubmatic\.com|rubiconproject\.com|openx\.net)$/i;
    const blockedQueryPattern = /[?&](clicktag|ad_id|zoneid|popunder|redirect_url|ad_slot|adunit|banner_id|camp_id|creative_id|aff_id|clickid)=/i;
    const directDownloadExtPattern = /\.(zip|rar|7z|tar|gz|bz2|xz|apk|apkm|xapk|ipa|exe|msi|dmg|iso|pdf|epub|mobi|mp4|mkv|webm|m3u8|mpd|mp3|flac|aac|ogg|wav|m4a|jpg|jpeg|png|webp|gif|doc|docx|xls|xlsx|ppt|pptx|csv|torrent)$/i;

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

    function isHostBlockedByNative(rawUrl) {
        try {
            if (window.OPDHost && typeof window.OPDHost.isBlockedAdOrPopupUrl === 'function') {
                return !!window.OPDHost.isBlockedAdOrPopupUrl(rawUrl, location.href);
            }
        } catch (_) {}
        return null;
    }

    function isSuspiciousPopupUrl(rawUrl) {
        if (!rawUrl || typeof rawUrl !== 'string') return false;
        const trimmed = rawUrl.trim();
        const lower = trimmed.toLowerCase();
        if (trimmed === '' || lower === 'about:blank' || lower.startsWith('blob:') || lower.startsWith('data:')) {
            return false;
        }
        if (lower.startsWith('javascript:')) {
            return true;
        }
        try {
            const parsed = new URL(trimmed, location.href);
            const nativeVerdict = isHostBlockedByNative(parsed.href);
            if (nativeVerdict === true) return true;
            if (blockedDomainPattern.test(parsed.hostname)) return true;
            if (blockedQueryPattern.test(parsed.search)) return true;
            if (/\/(popunder|popads|adserver|pagead)\b/i.test(parsed.pathname)) return true;
        } catch (_) {
            return false;
        }
        return false;
    }

    function isSameSiteOrTrustedUrl(rawUrl) {
        if (!rawUrl || typeof rawUrl !== 'string') return false;
        const trimmed = rawUrl.trim();
        const lower = trimmed.toLowerCase();
        if (trimmed === '#' || lower.startsWith('blob:') || lower.startsWith('data:')) {
            return true;
        }
        if (trimmed === '' || lower === 'about:blank' || lower.startsWith('javascript:')) {
            return false;
        }
        try {
            const parsed = new URL(trimmed, location.href);
            if (isTrustedUrlHost(parsed.href)) return true;
            if (directDownloadExtPattern.test(parsed.pathname || '')) return true;
            const currentBase = getRegistrableBase(location.hostname);
            const targetBase = getRegistrableBase(parsed.hostname);
            if (currentBase && targetBase && currentBase === targetBase) {
                return true;
            }
        } catch (_) {
            return false;
        }
        return false;
    }

    function isTransparentBackgroundStyle(style) {
        if (!style) return false;
        const bg = (style.backgroundColor || '').replace(/\s+/g, '').toLowerCase();
        const bgImage = style.backgroundImage || 'none';
        if (bgImage !== 'none') return false;
        if (bg === 'transparent' || bg === 'rgba(0,0,0,0)') return true;
        if (bg.startsWith('rgba(')) {
            const alpha = parseFloat(bg.slice(bg.lastIndexOf(',') + 1, -1));
            if (!isNaN(alpha) && alpha <= 0.05) return true;
        }
        return false;
    }

    function hasVisibleMediaOrText(el) {
        if (!el) return false;
        if ((el.innerText || '').trim().length > 0) return true;
        if (el.querySelector && el.querySelector('img, svg, canvas, video, audio, button, input, select, textarea, [role="button"], i[class], span[class*="icon"]')) {
            return true;
        }
        return false;
    }

    // Video players put a transparent, full-size layer over the <video> to receive taps (it toggles the
    // control bar, play/pause, fullscreen). That is structurally identical to a clickjack overlay, so it
    // used to be flagged as a trap (taps swallowed) or deleted by the sweep, which is why tapping a
    // playing video never brought up the controls. Layers that belong to a player are never traps.
    // Anchors and iframes are deliberately excluded: an invisible <a> over a player is the classic ad trap.
    const PLAYER_LAYER_SELECTOR = [
        '[class*="player" i]', '[id*="player" i]', '[class*="video" i]', '[id*="video" i]',
        '[class*="vjs" i]', '[class*="plyr" i]', '[class*="jw" i]', '[class*="mejs" i]',
        '[class*="shaka" i]', '[class*="dplayer" i]', '[class*="artplayer" i]', '[class*="art-" i]',
        '[class*="flowplayer" i]', '[class*="clappr" i]', '[class*="fp-" i]', '[role="application"]'
    ].join(',');

    function isMediaPlayerLayer(el) {
        try {
            if (!el || !(el instanceof Element)) return false;
            const tag = (el.tagName || '').toLowerCase();
            if (tag === 'a' || tag === 'iframe') return false;
            if (tag === 'video' || tag === 'audio') return true;
            if (el.closest && el.closest(PLAYER_LAYER_SELECTOR)) return true;
            const parent = el.parentElement;
            if (parent && parent.querySelector && parent.querySelector('video, audio')) return true;
            const videos = document.getElementsByTagName('video');
            if (videos.length) {
                const r = el.getBoundingClientRect();
                const n = Math.min(videos.length, 8);
                for (let i = 0; i < n; i++) {
                    const vr = videos[i].getBoundingClientRect();
                    if (vr.width < 80 || vr.height < 60) continue;
                    const w = Math.min(r.right, vr.right) - Math.max(r.left, vr.left);
                    const h = Math.min(r.bottom, vr.bottom) - Math.max(r.top, vr.top);
                    if (w > 0 && h > 0 && (w * h) >= vr.width * vr.height * 0.6) return true;
                }
            }
        } catch (_) {}
        return false;
    }

    function isInvisibleTrapElement(el) {
        if (!el || !(el instanceof Element)) return false;
        const tag = (el.tagName || '').toLowerCase();
        if (tag === 'html' || tag === 'body' || tag === 'main') return false;
        if (isMediaPlayerLayer(el)) return false;
        try {
            const style = window.getComputedStyle(el);
            if (!style) return false;
            const opacity = parseFloat(style.opacity);
            const rect = el.getBoundingClientRect();
            const vw = Math.max(window.innerWidth || document.documentElement.clientWidth || 1, 1);
            const vh = Math.max(window.innerHeight || document.documentElement.clientHeight || 1, 1);
            const coversLargeArea = rect.width >= vw * 0.45 && rect.height >= vh * 0.35;
            const zeroOpacity = !isNaN(opacity) && opacity < 0.15;
            const zeroFont = parseFloat(style.fontSize) === 0;
            const isTransparent = isTransparentBackgroundStyle(style);
            const pos = style.position;
            const hasContent = hasVisibleMediaOrText(el);

            if (tag === 'a') {
                if (zeroOpacity) return true;
                if (zeroFont && !el.querySelector('img, svg')) return true;
                if (coversLargeArea && (isTransparent || !hasContent)) return true;
                if ((pos === 'fixed' || pos === 'absolute') && rect.width >= 180 && rect.height >= 140 && !hasContent) {
                    return true;
                }
            } else if ((pos === 'fixed' || pos === 'absolute') && coversLargeArea) {
                if ((zeroOpacity || isTransparent) && !hasContent) {
                    return true;
                }
            }
        } catch (_) {}
        return false;
    }

    function classifyTapTarget(rawTarget) {
        const result = {
            time: Date.now(),
            isVisibleControl: false,
            isTrap: false,
            anchorHref: ''
        };
        try {
            const vw = Math.max(window.innerWidth || document.documentElement.clientWidth || 1, 1);
            const vh = Math.max(window.innerHeight || document.documentElement.clientHeight || 1, 1);
            let node = rawTarget instanceof Element ? rawTarget : (rawTarget && rawTarget.parentElement);

            while (node && node !== document.body && node !== document.documentElement) {
                if (isInvisibleTrapElement(node)) {
                    result.isTrap = true;
                    result.isVisibleControl = false;
                    if (node.tagName && node.tagName.toLowerCase() === 'a') {
                        result.anchorHref = node.getAttribute('href') || node.href || '';
                    }
                    return result;
                }

                const tag = (node.tagName || '').toLowerCase();
                const role = (node.getAttribute('role') || '').toLowerCase();
                const style = window.getComputedStyle(node);
                const rect = node.getBoundingClientRect();
                const opacity = style ? parseFloat(style.opacity) : 1;
                const isVisibleBox = rect.width >= 12 && rect.height >= 12 &&
                    (isNaN(opacity) || opacity >= 0.15) &&
                    (!style || (style.visibility !== 'hidden' && style.display !== 'none'));

                if (!result.isVisibleControl && isVisibleBox) {
                    if (tag === 'button' || tag === 'summary' || role === 'button' || role === 'menuitem') {
                        result.isVisibleControl = true;
                    } else if (tag === 'input') {
                        const inputType = (node.getAttribute('type') || 'text').toLowerCase();
                        if (inputType === 'button' || inputType === 'submit' || inputType === 'reset') {
                            result.isVisibleControl = true;
                        }
                    } else if (tag === 'video' || tag === 'audio') {
                        result.isVisibleControl = true;
                    } else if (tag === 'a') {
                        const href = node.getAttribute('href') || node.href || '';
                        result.anchorHref = href;
                        const isReasonableSize = (rect.width * rect.height) < (vw * vh * 0.45);
                        if (isReasonableSize && hasVisibleMediaOrText(node)) {
                            result.isVisibleControl = true;
                        } else if (!hasVisibleMediaOrText(node)) {
                            result.isTrap = true;
                            return result;
                        }
                    } else if (style && style.cursor === 'pointer' && rect.width <= vw * 0.88 && rect.height <= 120 && hasVisibleMediaOrText(node)) {
                        result.isVisibleControl = true;
                    }
                }
                node = node.parentElement;
            }
        } catch (_) {}
        return result;
    }

    let lastTrustedGesture = {
        time: 0,
        isVisibleControl: false,
        isTrap: false,
        anchorHref: ''
    };

    function recordTrustedGesture(ev) {
        if (!ev || !ev.isTrusted) return;
        if (ev.type === 'keydown') {
            lastTrustedGesture = {
                time: Date.now(),
                isVisibleControl: true,
                isTrap: false,
                anchorHref: ''
            };
            return;
        }
        const meta = classifyTapTarget(ev.target);
        lastTrustedGesture = meta;
    }

    function onTrustedInteraction(ev) {
        if (!ev || !ev.isTrusted) return;
        recordTrustedGesture(ev);
        if (!isShieldActive()) return;

        const trustedHost = isTrustedSite();
        if (lastTrustedGesture.isTrap && !trustedHost) {
            ev.preventDefault();
            ev.stopPropagation();
            ev.stopImmediatePropagation();
            if (ev.type === 'click') notifyPopupBlocked();
            return;
        }

        if (lastTrustedGesture.anchorHref && isSuspiciousPopupUrl(lastTrustedGesture.anchorHref)) {
            ev.preventDefault();
            ev.stopPropagation();
            ev.stopImmediatePropagation();
            if (ev.type === 'click') notifyPopupBlocked();
            return;
        }
    }

    window.addEventListener('pointerdown', onTrustedInteraction, true);
    window.addEventListener('touchstart', onTrustedInteraction, true);
    window.addEventListener('mousedown', onTrustedInteraction, true);
    window.addEventListener('click', onTrustedInteraction, true);
    window.addEventListener('keydown', recordTrustedGesture, true);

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
            // Avoid infinite anti-adblock removal/re-insertion loops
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
        ].join(',') + '{display:none!important;visibility:hidden!important;height:0!important;width:0!important;}';
        (document.head || document.documentElement).appendChild(styleEl);
    }

    if (document.head || document.documentElement) {
        ensureCosmeticStyles(false);
    } else {
        document.addEventListener('DOMContentLoaded', function() { ensureCosmeticStyles(false); }, { once: true });
    }

    function createUblockDecoyProxy() {
        return new Proxy(self, {
            get: function(target, prop) {
                if (prop === 'closed') return false;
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
            const rawUrl = args && args.length > 0 ? String(args[0] ?? '') : '';
            if (isSuspiciousPopupUrl(rawUrl)) {
                notifyPopupBlocked();
                return createUblockDecoyProxy();
            }

            if (!isPopupBlockerActive()) {
                return Reflect.apply(target, thisArg, args);
            }

            const elapsed = Date.now() - lastTrustedGesture.time;
            const trustedSite = isTrustedSite();

            if (trustedSite) {
                if (elapsed > 2500) {
                    notifyPopupBlocked();
                    return createUblockDecoyProxy();
                }
                return Reflect.apply(target, thisArg, args);
            }

            // Strict protection on untrusted hosts:
            // Require recent tap on a visible control AND non-blank same-site/trusted/download target
            if (elapsed > 1500 || lastTrustedGesture.isTrap || !lastTrustedGesture.isVisibleControl) {
                notifyPopupBlocked();
                return createUblockDecoyProxy();
            }
            const trimmedUrl = rawUrl.trim();
            if (trimmedUrl === '' || trimmedUrl.toLowerCase() === 'about:blank') {
                notifyPopupBlocked();
                return createUblockDecoyProxy();
            }
            if (!isSameSiteOrTrustedUrl(trimmedUrl)) {
                notifyPopupBlocked();
                return createUblockDecoyProxy();
            }

            return Reflect.apply(target, thisArg, args);
        }
    });

    try {
        // Keep data descriptor shape (writable) so anti-adblock checks on PropertyDescriptor.get don't trip
        Object.defineProperty(window, 'open', {
            configurable: true,
            writable: true,
            value: proxiedOpen
        });
    } catch (_) {
        window.open = proxiedOpen;
    }

    // Hook <form target="_blank"> submit popunders identically to anchor clicks
    function shouldBlockTargetBlankForm(formEl) {
        try {
            if (!isShieldActive() || !(formEl instanceof HTMLFormElement)) return false;
            const action = formEl.getAttribute('action') || formEl.action || location.href;
            if (isSuspiciousPopupUrl(action)) {
                notifyPopupBlocked();
                return true;
            }
            const targetAttr = (formEl.getAttribute('target') || formEl.target || '').toLowerCase();
            if (isPopupBlockerActive() && targetAttr === '_blank' && !isTrustedSite()) {
                const elapsed = Date.now() - lastTrustedGesture.time;
                if (elapsed > 1500 || lastTrustedGesture.isTrap || !lastTrustedGesture.isVisibleControl || !isSameSiteOrTrustedUrl(action)) {
                    notifyPopupBlocked();
                    return true;
                }
            }
        } catch (_) {}
        return false;
    }

    try {
        const origFormSubmit = HTMLFormElement.prototype.submit;
        HTMLFormElement.prototype.submit = new Proxy(origFormSubmit, {
            apply: function(target, thisArg, args) {
                if (shouldBlockTargetBlankForm(thisArg)) return undefined;
                return Reflect.apply(target, thisArg, args);
            }
        });
        if (typeof HTMLFormElement.prototype.requestSubmit === 'function') {
            const origReqSubmit = HTMLFormElement.prototype.requestSubmit;
            HTMLFormElement.prototype.requestSubmit = new Proxy(origReqSubmit, {
                apply: function(target, thisArg, args) {
                    if (shouldBlockTargetBlankForm(thisArg)) return undefined;
                    return Reflect.apply(target, thisArg, args);
                }
            });
        }
        window.addEventListener('submit', function(ev) {
            if (shouldBlockTargetBlankForm(ev.target)) {
                ev.preventDefault();
                ev.stopPropagation();
            }
        }, true);
    } catch (_) {}

    // Neutralize same-origin about:blank iframe.contentWindow.open escapes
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
                    if (isShieldActive() && thisArg instanceof HTMLAnchorElement) {
                        const href = thisArg.getAttribute('href') || thisArg.href || '';
                        if (isSuspiciousPopupUrl(href)) {
                            notifyPopupBlocked();
                            return undefined;
                        }
                        if (isPopupBlockerActive() && !isTrustedSite()) {
                            const hasDownloadAttr = thisArg.hasAttribute('download');
                            const isInPageExport = href.startsWith('blob:') || href.startsWith('data:');
                            if (!hasDownloadAttr && !isInPageExport) {
                                const elapsed = Date.now() - lastTrustedGesture.time;
                                if (elapsed > 1500 || lastTrustedGesture.isTrap || !lastTrustedGesture.isVisibleControl) {
                                    notifyPopupBlocked();
                                    return undefined;
                                }
                                if ((thisArg.getAttribute('target') || '').toLowerCase() === '_blank' && !isSameSiteOrTrustedUrl(href)) {
                                    notifyPopupBlocked();
                                    return undefined;
                                }
                            }
                        }
                    }
                } catch (_) {}
                return Reflect.apply(target, thisArg, args);
            }
        });
    } catch (_) {}

    const hijackEventTypes = /^(click|mousedown|mouseup|pointerdown|pointerup|touchstart|touchend|contextmenu|auxclick)$/i;
    const hijackHandlerPattern = /(popunder|popads|propeller|clickadu|adsterra|exoclick|hilltopads|monetag|adcash|trafficjunky|juicyads)/i;

    function wrapAddEventListener(origFn) {
        return new Proxy(origFn, {
            apply: function(target, thisArg, args) {
                try {
                    // Cheap checks first: pages call addEventListener thousands of times, and
                    // isShieldActive() is a synchronous call into the app.
                    const type = String(args[0] || '');
                    const isRootTarget = (
                        thisArg === window ||
                        thisArg === document ||
                        thisArg === document.documentElement ||
                        thisArg === document.body
                    );
                    if (isRootTarget && hijackEventTypes.test(type) && isShieldActive()) {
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
            // Pages may not swap the prototype method back. But assigning `el.addEventListener = fn` on
            // one object must still work as it does in plain JavaScript (an own property on that object).
            // YouTube's player element (#movie_player) publishes its API this way. When the assignment was
            // swallowed, m.youtube.com's controls never received player events: no control overlay, and
            // no double-tap seek.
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

    try {
        if (self.navigation && typeof self.navigation.addEventListener === 'function') {
            self.navigation.addEventListener('navigate', function(ev) {
                try {
                    if (!isShieldActive()) return;
                    const destUrl = ev.destination && ev.destination.url ? ev.destination.url : '';
                    if (!destUrl) return;
                    if (isSuspiciousPopupUrl(destUrl)) {
                        ev.preventDefault();
                        notifyPopupBlocked();
                        return;
                    }
                    if (isPopupBlockerActive() && !isTrustedSite()) {
                        const elapsed = Date.now() - lastTrustedGesture.time;
                        if (elapsed > 1500 && !isSameSiteOrTrustedUrl(destUrl)) {
                            ev.preventDefault();
                            notifyPopupBlocked();
                        }
                    }
                } catch (_) {}
            });
        }
    } catch (_) {}

    function isProtectedUiNode(el) {
        if (!el || !(el instanceof Element)) return true;
        const tag = (el.tagName || '').toLowerCase();
        if (tag === 'html' || tag === 'body' || tag === 'main' || tag === 'video' || tag === 'audio' || tag === 'mdm-video-button') return true;
        if (el.id === 'movie_player' || el.id === '__opd_video_pill_host' || el.id === 'app' || el.id === 'root' || el.id === 'drive_main_page') return true;
        const role = (el.getAttribute('role') || '').toLowerCase();
        if (role === 'main' || role === 'application' || role === 'dialog') return true;
        if (el.querySelector && el.querySelector('video, audio, canvas, button, input, select, textarea, [role="button"], [role="main"], [role="dialog"], #movie_player')) {
            return true;
        }
        return false;
    }

    function sweepClickjackOverlays(fromMutation) {
        try {
            if (document.hidden) return;
            ensureCosmeticStyles(!!fromMutation);
            if (!isShieldActive() || isTrustedSite()) return;

            if (document.body && document.body.onclick && hijackHandlerPattern.test(String(document.body.onclick))) {
                document.body.onclick = null;
            }
            if (document.onclick && hijackHandlerPattern.test(String(document.onclick))) {
                document.onclick = null;
            }

            const docEl = document.documentElement;
            const bodyEl = document.body;
            if (!docEl) return;

            const vw = Math.min(docEl.clientWidth || window.innerWidth, window.innerWidth || 0);
            const vh = Math.min(docEl.clientHeight || window.innerHeight, window.innerHeight || 0);
            if (vw <= 0 || vh <= 0) return;

            // Pre-filter cheaply to avoid forced style/layout recalculation across hundreds of benign nodes
            const iframes = document.getElementsByTagName('iframe');
            for (let f = 0; f < iframes.length; f++) {
                patchChildFrameOpen(iframes[f]);
            }

            const candidates = document.querySelectorAll(
                'a[target="_blank"], iframe, ins, div[style*="fixed"], div[style*="absolute"], span[style*="fixed"], span[style*="absolute"], section[style*="fixed"], aside[style*="fixed"]'
            );
            const limit = Math.min(candidates.length, 400);
            for (let i = 0; i < limit; i++) {
                const el = candidates[i];
                if (!el || isProtectedUiNode(el) || isMediaPlayerLayer(el)) continue;

                const tag = el.tagName.toLowerCase();
                if (tag === 'iframe') {
                    const quickSrc = el.src || el.getAttribute('src') || '';
                    if (quickSrc && isSuspiciousPopupUrl(quickSrc)) {
                        el.style.setProperty('pointer-events', 'none', 'important');
                        el.style.setProperty('display', 'none', 'important');
                        el.remove();
                        continue;
                    }
                }

                const style = window.getComputedStyle(el);
                if (!style || style.pointerEvents === 'none') continue;

                const pos = style.position;
                if (pos !== 'fixed' && pos !== 'absolute') continue;

                const rect = el.getBoundingClientRect();
                const coversViewport = (rect.width >= vw * 0.5 && rect.height >= vh * 0.4);
                const isLargePositionedAnchor = tag === 'a' && rect.width >= 180 && rect.height >= 140;
                if (!coversViewport && !isLargePositionedAnchor) continue;

                const zIndex = parseInt(style.zIndex, 10);
                const opacity = parseFloat(style.opacity);
                const isTransparentBg = isTransparentBackgroundStyle(style);
                const isZeroOpacity = !isNaN(opacity) && opacity < 0.15;
                const hasOverlayZ = !isNaN(zIndex) && zIndex >= 10;
                const hasContent = hasVisibleMediaOrText(el);

                const rawSrc = tag === 'iframe' ? (el.src || el.getAttribute('src') || '') : '';
                const isSuspiciousIframe = tag === 'iframe' && rawSrc !== '' && isSuspiciousPopupUrl(rawSrc);
                const isEmptyOverlayDiv = (isZeroOpacity || isTransparentBg) && hasOverlayZ && !hasContent;
                const isBareAnchorTrap = tag === 'a' && !hasContent && (
                    el.getAttribute('target') === '_blank' ||
                    isZeroOpacity ||
                    isTransparentBg ||
                    isSuspiciousPopupUrl(el.href || '')
                );

                if (isSuspiciousIframe || isEmptyOverlayDiv || isBareAnchorTrap) {
                    el.style.setProperty('pointer-events', 'none', 'important');
                    el.style.setProperty('display', 'none', 'important');
                    el.remove();
                    if (bodyEl) bodyEl.style.setProperty('overflow', 'auto', 'important');
                    docEl.style.setProperty('overflow', 'auto', 'important');
                }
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
    window.__opdSyncProtectionState = function() { sweepClickjackOverlays(false); };
    sweepClickjackOverlays(false);
    document.addEventListener('DOMContentLoaded', function() { sweepClickjackOverlays(false); }, true);
    window.addEventListener('load', function() { sweepClickjackOverlays(false); }, true);
    setInterval(function() { sweepClickjackOverlays(false); }, 4000);

    if (window.MutationObserver) {
        const startObserver = function() {
            const root = document.documentElement || document;
            if (!root) return;
            new MutationObserver(function() {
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
