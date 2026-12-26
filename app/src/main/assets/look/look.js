// Runs before the page's own scripts (PageLook.kt). Adds look.css, the iPhone app's tab icons and its long press menu.
(function () {
  if (window.top !== window || !window.TimeLogAndroid || window.timeLogLook) return;
  window.timeLogNativeMenu = true;   // the page then marks each row and tile that has a menu (a link to #m-N)
  var post = function (o) { TimeLogAndroid.postMessage(JSON.stringify(o)); };

  // Our own drawings in the iPhone icons' shapes: SF Symbols may only be used on Apple's devices.
  var line = function (d, w) { return '<path d="' + d + '" fill="none" stroke="currentColor" stroke-width="' + (w || 1.8) + '" stroke-linecap="round" stroke-linejoin="round"/>'; };
  var fill = function (d) { return '<path d="' + d + '" fill="currentColor" stroke="none"/>'; };
  var TABS = {
    now: line("M12 3.1a8.9 8.9 0 1 0 0 17.8a8.9 8.9 0 0 0 0-17.8ZM12 6.9V12H8.1"),
    gaps: '<circle cx="12" cy="12" r="8.9" fill="none" stroke="currentColor" stroke-width="1.8" stroke-dasharray="4.6 2.39" stroke-dashoffset="2.3" stroke-linecap="butt"/>',
    week: fill("M4.3 9.2h2.2a.8.8 0 0 1 .8.8v7.6H3.5V10a.8.8 0 0 1 .8-.8ZM9 4h2.2a.8.8 0 0 1 .8.8v12.8H8.2V4.8A.8.8 0 0 1 9 4ZM13.7 6.3h2.2a.8.8 0 0 1 .8.8v10.5h-3.8V7.1a.8.8 0 0 1 .8-.8ZM18.4 11.2h1.7a.8.8 0 0 1 .8.8v5.6h-3.3V12a.8.8 0 0 1 .8-.8ZM3 19.2h18a.7.7 0 0 1 0 1.4H3a.7.7 0 0 1 0-1.4Z"),
    settings: line("M3 6.2h11.3M18.9 6.2H21M3 12h2.1M9.7 12H21M3 17.8h11.3M18.9 17.8H21", 1.6) +
      line("M14.3 6.2a2.3 1.7 0 1 0 4.6 0a2.3 1.7 0 1 0-4.6 0ZM5.1 12a2.3 1.7 0 1 0 4.6 0a2.3 1.7 0 1 0-4.6 0ZM14.3 17.8a2.3 1.7 0 1 0 4.6 0a2.3 1.7 0 1 0-4.6 0Z", 1.6)
  };
  var ICONS = {
    "play.fill": fill("M7 5.2c0-.9.9-1.4 1.7-1l11 6.9c.7.4.7 1.4 0 1.8l-11 6.9c-.8.4-1.7-.1-1.7-1Z"),
    "square.on.square": line("M8.6 7.6h9.6a2.2 2.2 0 0 1 2.2 2.2v8.4a2.2 2.2 0 0 1-2.2 2.2H9.8a2.2 2.2 0 0 1-2.2-2.2V9.8a2.2 2.2 0 0 1 1-1.9M7.4 16.4H5.8a2.2 2.2 0 0 1-2.2-2.2V5.8a2.2 2.2 0 0 1 2.2-2.2h8.4a2.2 2.2 0 0 1 2.2 2.2v1.6", 1.6),
    "clock.arrow.circlepath": line("M4.2 12a8.2 8.2 0 1 1 2.5 5.9M12.4 7.4V12l3 2.6", 1.6) + fill("M1.6 11h5.2c.5 0 .7.5.4.9l-2.6 3.2c-.2.3-.6.3-.8 0l-2.6-3.2c-.3-.4-.1-.9.4-.9Z"),
    "pencil": line("M16.6 4.4a1.9 1.9 0 0 1 2.7 0l.3.3a1.9 1.9 0 0 1 0 2.7L8.3 18.7l-4.1 1.1 1.1-4.1Z", 1.6),
    "trash": line("M4 6.3h16M5.8 6.3l.8 12.4a2.1 2.1 0 0 0 2.1 2h6.6a2.1 2.1 0 0 0 2.1-2l.8-12.4M9 6.1V4.8a1.6 1.6 0 0 1 1.6-1.6h2.8A1.6 1.6 0 0 1 15 4.8v1.3M9.4 10l.3 7M12 10v7M14.6 10l-.3 7", 1.5),
    "stop.circle": line("M12 3.1a8.9 8.9 0 1 0 0 17.8a8.9 8.9 0 0 0 0-17.8Z", 1.6) + fill("M9.7 8.6h4.6c.6 0 1.1.5 1.1 1.1v4.6c0 .6-.5 1.1-1.1 1.1H9.7c-.6 0-1.1-.5-1.1-1.1V9.7c0-.6.5-1.1 1.1-1.1Z"),
    "plus": line("M12 4.5v15M4.5 12h15", 1.8)
  };
  var svg = function (inside) { return '<svg viewBox="0 0 24 24" aria-hidden="true">' + (inside || "") + "</svg>"; };

  // The page fills the whole screen like on the iPhone. A WebView doesn't tell a page how much of it the status and
  // navigation bars cover (or does, depending on its version), so the app does, in --safe-*.
  var full = false;   // the page makes room for the bars itself
  function dress() {
    if (!document.body) return false;   // the page's styles are complete once its body starts
    seek.disconnect();
    document.querySelectorAll("style").forEach(function (s) {
      var t = s.textContent, n = t.replace(/env\(\s*safe-area-inset-(top|right|bottom|left)[^)]*\)/g, "var(--safe-$1, 0px)");
      if (n !== t) { s.textContent = n; full = true; }
    });
    var s = document.createElement("style");
    s.textContent = window.__tlCss; delete window.__tlCss;
    document.head.appendChild(s);
    return true;
  }
  var seek = new MutationObserver(dress);
  if (!dress()) seek.observe(document, { childList: true, subtree: true });

  document.addEventListener("DOMContentLoaded", function () {
    Object.keys(TABS).forEach(function (k, i) {
      var tab = document.getElementById("tab-" + k); if (!tab) return;
      [tab.querySelector("svg"), document.querySelector("#tab-lens-row span:nth-child(" + (i + 1) + ") svg")].forEach(function (x) { if (x) x.innerHTML = TABS[k]; });
    });
    post({ look: full });
  });

  var lang = function () { post({ lang: document.documentElement.lang === "en" ? "en" : "fil" }); };   // for "Sure" and "Wag na"
  new MutationObserver(lang).observe(document.documentElement, { attributes: true, attributeFilter: ["lang"] });

  // Continue with Google goes to the app. The page up to 0.9.3 only knew how to ask the iPhone's.
  document.addEventListener("click", function (e) {
    if (!window.timeLogNativeGoogle || !e.target.closest || !e.target.closest("#login-google")) return;
    e.preventDefault(); e.stopImmediatePropagation(); post({ googleSignIn: true });
  }, true);

  // ---------- long press ----------
  var open = null, rowOf = function (id) { return document.querySelector('a[href="#m-' + (+id) + '"]'); };
  function close(now) {
    if (!open) return false;
    var x = open; open = null;
    x.classList.add("gone"); setTimeout(function () { x.remove(); }, now ? 0 : 170);
    return true;
  }
  function menu(id) {
    var el = rowOf(id), rect = window.timeLogMenuRect && timeLogMenuRect(id), items = window.timeLogMenu ? timeLogMenu(id) : [];
    if (!el || !rect || !items.length) return;
    close(true);
    var root = document.createElement("div"), lift = document.createElement("div"), list = document.createElement("div"), copy = el.cloneNode(true);
    var W = innerWidth, H = innerHeight, x = rect[0], y = rect[1], w = rect[2], h = rect[3], tall = items.length * 42 + 20, css = getComputedStyle(document.documentElement);
    var top = (parseFloat(css.getPropertyValue("--safe-top")) || 0) + 8, bottom = H - (parseFloat(css.getPropertyValue("--safe-bottom")) || 0) - 12;
    root.id = "tl-menu"; list.className = "list"; list.setAttribute("role", "menu");
    copy.removeAttribute("href"); copy.removeAttribute("id");
    lift.className = "lift" + (el.classList.contains("row") ? " row-lift" : "");
    lift.style.cssText = "left:" + x + "px;top:" + y + "px;width:" + w + "px;height:" + h + "px";
    lift.appendChild(copy);
    var below = y + h + 12 + tall <= bottom, left = x + w / 2 > W * .6 ? x + w - 250 : x;
    list.style.left = Math.max(12, Math.min(left, W - 262)) + "px";
    list.style.top = (below ? y + h + 12 : Math.max(top, y - 12 - tall)) + "px";
    list.style.transformOrigin = (left === x ? "20%" : "80%") + (below ? " 0" : " 100%");
    items.forEach(function (m, i) {
      var b = document.createElement("button");
      b.type = "button"; b.setAttribute("role", "menuitem"); if (m[2]) b.className = "red";
      b.innerHTML = svg(ICONS[m[1]]); b.appendChild(document.createTextNode(m[0]));
      b.addEventListener("click", function (e) { e.stopPropagation(); close(); setTimeout(function () { timeLogMenuAct(i); }, 50); });
      list.appendChild(b);
    });
    root.append(lift, list);
    root.addEventListener("click", function () { if (Date.now() - born > 350) close(); });
    var born = Date.now();
    document.body.appendChild(root);
    open = root;
  }
  // On a phone that's lagging, a hold can come in as a tap, and a tap on a tile starts it. The finger's own times tell.
  var down = 0;
  document.addEventListener("pointerdown", function (e) { down = e.timeStamp; }, true);
  document.addEventListener("click", function (e) {
    var a = e.isTrusted && e.detail && down && e.timeStamp - down > 450 && e.target.closest && e.target.closest('a[href^="#m-"]');
    if (!a) return;
    e.preventDefault(); e.stopImmediatePropagation();
    if (!open) menu(a.getAttribute("href").slice(3));
  }, true);
  window.timeLogLook = { menu: menu, back: function () { return window.timeLogPick && timeLogPick.back() || close(); } };
})();
