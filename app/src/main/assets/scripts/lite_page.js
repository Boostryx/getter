// Lite mode, for pages that are too much for the phone's graphics chip: no 3D graphics, no blurred glass
// and no animations that never end. Only runs on the sites the user picked.
(function() {
    try {
        if (!window.OPDHost || !OPDHost.isLitePage(window.top === window ? location.href : '')) return;
    } catch (_) { return; }

    // Sites check for these and show a picture or nothing instead.
    [window.HTMLCanvasElement, window.OffscreenCanvas].forEach(function(type) {
        if (!type) return;
        const getContext = type.prototype.getContext;
        type.prototype.getContext = function(kind) {
            return /webgl|webgpu/i.test(String(kind)) ? null : getContext.apply(this, arguments);
        };
    });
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
