// The iPhone's time wheels and calendar for the page's time and date fields, instead of Android's own dialogs.
(function () {
  if (window.top !== window || !window.TimeLogAndroid || window.timeLogPick) return;
  var make = function (tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; };
  var two = function (n) { return (n < 10 ? "0" : "") + n; };
  var tick = function () { TimeLogAndroid.postMessage('{"haptic":"select"}'); };
  var set = function (field, v) {   // the same two events the browser sends
    if (field.value === v) return;
    field.value = v;
    field.dispatchEvent(new Event("input", { bubbles: true })); field.dispatchEvent(new Event("change", { bubbles: true }));
  };
  var open = null;
  function close() {
    if (!open) return false;
    var x = open; open = null;
    x.classList.add("gone"); setTimeout(function () { x.remove(); }, 170);
    return true;
  }

  // Glass over the page beside the field, with Reset and a check at the bottom.
  function show(field, body, tall, reset) {
    close();
    var root = make("div"), box = make("div", "tl-glass"), foot = make("div", "foot"), r = field.getBoundingClientRect();
    var W = innerWidth, H = innerHeight, css = getComputedStyle(document.documentElement), w = Math.min(352, W - 32), was = field.value;
    var top = (parseFloat(css.getPropertyValue("--safe-top")) || 0) + 8, bottom = H - (parseFloat(css.getPropertyValue("--safe-bottom")) || 0) - 12;
    root.id = "tl-pick"; box.setAttribute("role", "dialog"); box.setAttribute("aria-label", field.getAttribute("aria-label") || "");
    var y = r.bottom + 10 + tall <= bottom ? r.bottom + 10 : r.top - 10 - tall >= top ? r.top - 10 - tall : Math.max(top, bottom - tall);
    box.style.cssText = "width:" + w + "px;height:" + tall + "px;left:" + Math.max(16, Math.min(r.left + r.width / 2 - w / 2, W - w - 16)) + "px;top:" + y + "px;transform-origin:" + (y < r.top ? "50% 100%" : "50% 0");
    var undo = make("button", "undo", "Reset"), ok = make("button", "ok");
    undo.type = ok.type = "button"; ok.setAttribute("aria-label", "Done");
    ok.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5.5 13.2l4.3 5.2 8.8-12.8" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"/></svg>';
    undo.addEventListener("click", function () { set(field, was); reset(was); });
    ok.addEventListener("click", close);
    foot.append(undo, ok); box.append(body, foot); root.appendChild(box);
    root.addEventListener("click", function (e) { if (e.target === root) close(); });
    document.body.appendChild(root);
    open = root;
  }

  // ---------- time ----------
  var ROW = 32;
  /** One wheel. [loop]: it goes round. Tells [turned] the row it's on whenever that changes. */
  function wheel(names, at, loop, cls, turned) {
    var n = names.length, times = loop ? Math.max(5, Math.ceil(240 / n)) : 1, el = make("div", "wheel " + cls), rows = [], now = -1, ask = 0, first = true;
    el.setAttribute("role", "listbox"); el.tabIndex = 0;
    for (var k = 0; k < times; k++) names.forEach(function (name) { var o = make("div", "", name); o.setAttribute("role", "option"); rows.push(o); el.appendChild(o); });
    var home = function (i) { return (loop ? Math.floor(times / 2) * n : 0) + i; };
    function draw() {
      ask = 0;
      var pos = el.scrollTop / ROW, mid = Math.round(pos);
      for (var i = Math.max(0, mid - 6); i <= Math.min(rows.length - 1, mid + 6); i++) {   // rows roll away around a drum
        var d = i - pos, deg = d * 19, far = Math.abs(deg) >= 88;
        rows[i].style.cssText = far ? "opacity:0" : "transform:translateY(" + (Math.sin(deg * Math.PI / 180) * 96.5 - d * ROW) + "px) scaleY(" + Math.cos(deg * Math.PI / 180) + ");opacity:" + (Math.abs(d) < .5 ? 1 : .42 * Math.cos(deg * Math.PI / 180) + .06);
      }
      mid = Math.max(0, Math.min(rows.length - 1, mid));
      if (mid !== now) {
        if (now >= 0 && rows[now]) rows[now].removeAttribute("aria-selected");
        now = mid; rows[mid].setAttribute("aria-selected", "true");
        if (!first) { tick(); turned(mid % n); }
      }
      first = false;
    }
    el.addEventListener("scroll", function () { if (!ask) ask = requestAnimationFrame(draw); }, { passive: true });
    el.addEventListener("click", function (e) { var i = rows.indexOf(e.target); if (i >= 0) el.scrollTo({ top: i * ROW, behavior: "smooth" }); });
    el.go = function (i) { first = true; now = -1; el.scrollTop = home(i) * ROW; draw(); };
    el.ready = function () { el.go(at); };
    return el;
  }
  function time(field) {
    var parts = function (v) { var m = /^(\d\d):(\d\d)/.exec(v), d = new Date(); return m ? [+m[1], +m[2]] : [d.getHours(), d.getMinutes()]; };
    var t = parts(field.value), h = t[0], min = t[1], hours = [], mins = [];
    for (var i = 0; i < 12; i++) hours.push(String(i || 12));
    for (i = 0; i < 60; i++) mins.push(two(i));
    var save = function () { set(field, two(h) + ":" + two(min)); };
    var body = make("div", "wheels");
    var a = wheel(hours, h % 12, true, "h", function (i) { h = (h >= 12 ? 12 : 0) + i; save(); });
    var b = wheel(mins, min, true, "m", function (i) { min = i; save(); });
    var c = wheel(["AM", "PM"], h >= 12 ? 1 : 0, false, "p", function (i) { h = h % 12 + i * 12; save(); });
    body.append(a, b, c);
    show(field, body, 298, function (was) { t = parts(was); h = t[0]; min = t[1]; a.go(h % 12); b.go(min); c.go(h >= 12 ? 1 : 0); });
    a.ready(); b.ready(); c.ready();
  }

  // ---------- date ----------
  function date(field) {
    var key = function (y, m, d) { return y + "-" + two(m + 1) + "-" + two(d); }, now = new Date(), today = key(now.getFullYear(), now.getMonth(), now.getDate());
    var body = make("div", "cal"), head = make("div", "head"), title = make("b"), grid = make("div", "days"), at = (field.value || today).split("-").map(Number), y = at[0], m = at[1] - 1;
    var arrow = function (name, d, by) {
      var b = make("button"); b.type = "button"; b.setAttribute("aria-label", name);
      b.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="' + d + '" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round"/></svg>';
      b.addEventListener("click", function () { m += by; if (m < 0) { m = 11; y--; } if (m > 11) { m = 0; y++; } draw(); });
      return b;
    };
    var back = arrow("Previous month", "M15 5l-7 7 7 7", -1), next = arrow("Next month", "M9 5l7 7-7 7", 1);
    head.append(title, back, next); body.append(head, grid);
    function draw() {
      title.textContent = new Date(y, m, 1).toLocaleDateString("en-US", { month: "long", year: "numeric" });
      back.disabled = !!field.min && key(y, m, 1) <= field.min; next.disabled = !!field.max && key(y, m, 31) >= field.max;
      grid.textContent = "";
      ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"].forEach(function (d) { grid.appendChild(make("span", "", d)); });
      for (var i = new Date(y, m, 1).getDay(); i > 0; i--) grid.appendChild(make("i"));
      for (var d = 1, last = new Date(y, m + 1, 0).getDate(); d <= last; d++) (function (k, d) {
        var b = make("button", (k === field.value ? "on " : "") + (k === today ? "today" : ""), d);
        b.type = "button"; b.disabled = !!field.min && k < field.min || !!field.max && k > field.max;
        b.setAttribute("aria-label", new Date(y, m, d).toLocaleDateString("en-US", { month: "long", day: "numeric", year: "numeric" }));
        if (k === field.value) b.setAttribute("aria-pressed", "true");
        b.addEventListener("click", function () { tick(); set(field, k); draw(); });
        grid.appendChild(b);
      })(key(y, m, d), d);
    }
    draw();
    show(field, body, 414, function (was) { at = (was || today).split("-").map(Number); y = at[0]; m = at[1] - 1; draw(); });
  }

  document.addEventListener("click", function (e) {
    var f = e.target;
    if (!f || f.tagName !== "INPUT" || f.type !== "time" && f.type !== "date" || f.disabled || f.readOnly) return;
    e.preventDefault(); e.stopPropagation();   // Android's own dialog stays closed
    f.blur();
    (f.type === "time" ? time : date)(f);
  }, true);
  window.timeLogPick = { back: close };
})();
