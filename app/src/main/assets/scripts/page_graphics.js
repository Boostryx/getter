// Keeps pages from doing things that crash the phone's graphics driver, and Getter with it.
//
// "careful", on phones with an old driver: pictures a page paints out of sight are painted by the processor.
// A picture of many thousand small lines made the driver of the Adreno 610 freeze and crash seconds later.
//
// "lite", on the sites the user picked: also no 3D graphics, no blurred glass and no animations that never end.
(function() {
    // Human checks look at the browser itself, so they get it as it is.
    if (location.hostname === 'challenges.cloudflare.com') return;
    let mode = '';
    try { mode = OPDHost.graphicsMode(window.top === window ? location.href : ''); } catch (_) {}
    if (mode !== 'careful' && mode !== 'lite') return;
    const lite = mode === 'lite';

    [window.HTMLCanvasElement, window.OffscreenCanvas].forEach(function(type) {
        if (!type) return;
        const getContext = type.prototype.getContext;
        type.prototype.getContext = function(kind, options) {
            // Sites check for this and show a picture or nothing instead.
            if (lite && /webgl|webgpu/i.test(String(kind))) return null;
            if (kind === '2d' && !this.isConnected) {
                // The browser's own way to ask for a canvas that isn't kept in the graphics chip.
                return getContext.call(this, kind, Object.assign({}, options, { willReadFrequently: true }));
            }
            return getContext.apply(this, arguments);
        };
    });
    if (!lite) return;

    // A canvas handed to a worker would get around the check above.
    if (window.HTMLCanvasElement) delete HTMLCanvasElement.prototype.transferControlToOffscreen;

    // Not a <style> element: many sites don't allow those to be added.
    try {
        const sheet = new CSSStyleSheet();
        // Animations run once instead of never, so that text that fades in still appears.
        sheet.replaceSync('*, *::before, *::after {' +
            '-webkit-backdrop-filter: none !important; backdrop-filter: none !important;' +
            'will-change: auto !important; animation-iteration-count: 1 !important }');
        const add = function() {
            if (document.adoptedStyleSheets.indexOf(sheet) === -1) {
                document.adoptedStyleSheets = Array.from(document.adoptedStyleSheets).concat(sheet);
            }
        };
        add();
        document.addEventListener('DOMContentLoaded', add);
        window.addEventListener('load', add);
    } catch (_) {}
})();
