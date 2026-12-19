/* MetroMax introduction site. Classic script (works from file://), no libraries, no network.
   Light by design: one IntersectionObserver, animations only while their section is on screen,
   and everything stops under prefers-reduced-motion. */
(function () {
  "use strict";
  var reduce = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  var english = document.documentElement.lang === "en";
  var fa = function (n) { return english ? String(n) : String(n).replace(/\d/g, function (d) { return "۰۱۲۳۴۵۶۷۸۹"[d]; }); };

const menuKey = $(".menu-key");
const navigation = $("#sections");
menuKey.hidden = false;
function showMenu(open) {
  menuKey.setAttribute("aria-expanded", String(open));
  navigation.classList.toggle("open", open);
}
menuKey.addEventListener("click", () => showMenu(!navigation.classList.contains("open")));
document.addEventListener("click", event => {
  if (!menuKey.contains(event.target)) showMenu(false);
});
document.addEventListener("keydown", event => {
  if (event.key === "Escape" && navigation.classList.contains("open")) {
    showMenu(false);
    menuKey.focus();
  }
});

var themeToggle = $("#theme-toggle");
  if (themeToggle) {
    var root = document.documentElement;
    var themeColor = $('meta[name="theme-color"]');
    var light = root.dataset.theme === "light";
    themeToggle.setAttribute("aria-pressed", String(light));
    themeToggle.hidden = false;
    themeToggle.addEventListener("click", function () {
      light = !light;
      var theme = light ? "light" : "dark";
      root.dataset.theme = theme;
      themeColor.content = light ? "#f4faff" : "#102641";
      themeToggle.setAttribute("aria-pressed", String(light));
      try { localStorage.setItem("metromax-theme", theme); } catch (error) { console.warn("MetroMax theme preference:", error); }
    });
  }

  /* ---- one observer for reveals, "live" sections (animations run only on screen), counters, bars ---- */
  var io = new IntersectionObserver(function (entries) {
    entries.forEach(function (e) {
      var el = e.target;
      if (el.hasAttribute("data-live")) el.style.setProperty("--run", e.isIntersecting ? "running" : "paused");
      if (el._onView) el._onView(e.isIntersecting);
      if (!e.isIntersecting) return;
      if (el.classList.contains("rv")) el.classList.add("in");
      if (el.hasAttribute("data-in")) el.classList.add("in");
      if (el.hasAttribute("data-count") && !el._counted) { el._counted = true; count(el); }
    });
  }, { threshold: 0.15, rootMargin: "0px 0px -6% 0px" });
  function watch(el, onView) { if (onView) el._onView = onView; io.observe(el); }
  $$(".rv, [data-live], [data-in], [data-count]").forEach(function (el) { watch(el); });

  function count(el) {
    var to = +el.getAttribute("data-count"), suffix = el.getAttribute("data-suffix") || "";
    if (reduce) { el.textContent = fa(to) + suffix; return; }
    var t0 = performance.now(), dur = 1500;
    (function tick(t) {
      var k = Math.min(1, (t - t0) / dur), e = 1 - Math.pow(1 - k, 3);
      el.textContent = fa(Math.round(to * e)) + suffix;
      if (k < 1) requestAnimationFrame(tick);
    })(t0);
  }

  /* ---- top bar turns solid after the hero ---- */
  var bar = $(".bar");
  function onScroll() { bar.classList.toggle("solid", window.scrollY > 40); }
  window.addEventListener("scroll", onScroll, { passive: true }); onScroll();

  /* ---- story: the sticky phone follows the step in view ---- */
  var steps = $$(".step"), screens = $$("[data-scr]");
  if (steps.length) {
    var current = -1;
    var setStep = function (i) {
      if (i === current) return; current = i;
      steps.forEach(function (s, k) { s.classList.toggle("active", k === i); });
      screens.forEach(function (s) { s.classList.toggle("on", +s.getAttribute("data-scr") === i); });
    };
    setStep(0);
    // The step nearest the middle of the window is the one the phone follows (checked on scroll, once a frame,
    // and only while the story is on screen).
    var storyEl = $("#story"), ticking = false, storyVisible = false;
    var pick = function () {
      ticking = false;
      var mid = window.innerHeight * 0.5, best = 0, bestD = 1e9;
      // On narrow screens the sticky preview covers the top of the reading area.
      if (window.innerWidth < 900) {
        mid += document.querySelector(".story-phone").getBoundingClientRect().bottom / 2;
      }
      steps.forEach(function (s, i) {
        var r = s.getBoundingClientRect(), d = Math.abs(r.top + r.height / 2 - mid);
        if (d < bestD) { bestD = d; best = i; }
      });
      setStep(best);
    };
    window.addEventListener("scroll", function () {
      if (storyVisible && !ticking) { ticking = true; requestAnimationFrame(pick); }
    }, { passive: true });
    watch(storyEl, function (vis) { storyVisible = vis; if (vis) pick(); });
  }

  /* ---- the real metro map: drawn from the data in mapdata.js ---- */
  var data = window.METRO_MAP, host = $("#map");
  if (data && host) {
    var NS = "http://www.w3.org/2000/svg";
    var mk = function (tag, attrs, parent) {
      var el = document.createElementNS(NS, tag);
      for (var k in attrs) el.setAttribute(k, attrs[k]);
      if (parent) parent.appendChild(el); return el;
    };
    var svg = mk("svg", { viewBox: "0 0 " + data.w + " " + data.h, "class": "map-svg", role: "img", "aria-label": english ? "Tehran metro map" : "نقشهٔ مترو تهران" }, host);
    var gLines = mk("g", {}, svg), gSt = mk("g", {}, svg), gLbl = mk("g", {}, svg), gTr = mk("g", {}, svg);
    var paths = {};
    data.lines.forEach(function (l) {
      var p = mk("path", { d: l.d, "class": "ln", stroke: l.color, "data-line": l.id }, gLines);
      var len = p.getTotalLength(); p._len = len;
      p.style.strokeDasharray = len; p.style.strokeDashoffset = reduce ? 0 : len;
      p.style.transition = reduce ? "none" : "stroke-dashoffset 2.2s cubic-bezier(.4,.1,.2,1) " + (data.lines.indexOf(l) * 0.18) + "s, opacity .35s";
      paths[l.id] = p;
    });
    data.dots.forEach(function (d) { mk("circle", { cx: d[0], cy: d[1], r: d[2] ? 8 : 5.5, "class": "st" + (d[2] ? " hub" : "") }, gSt); });
    var stations = {
      "میدان محمدیه": "Mohammadiyeh", "امام خمینی": "Imam Khomeini",
      "دروازه دولت": "Darvazeh Dowlat", "دکتر شریعتی": "Dr Shariati",
      "تجریش": "Tajrish", "صادقیه": "Sadeghieh", "شهید نواب صفوی": "Navvab Safavi",
      "فرهنگسرا": "Farhangsara", "شهید قدوسی": "Ghodousi", "راه آهن": "Rah Ahan",
      "علامه جعفری": "Allameh Jafari", "ارم سبز": "Eram-e Sabz",
      "میدان آزادی": "Meydan-e Azadi", "ورزشگاه آزادی": "Azadi Stadium", "بسیج": "Basij"
    };
    var you = null;
    data.names.forEach(function (n) {
      var t = mk("text", { x: n.x + (n.p === "t" ? -14 : -14), y: n.y + (n.p === "t" ? -14 : 30), "class": "lbl", "text-anchor": english ? "end" : "start" }, gLbl);
      t.textContent = english ? stations[n.n] || n.n : n.n;
      if (n.n === "میدان محمدیه") you = n;
    });
    if (you) {
      mk("circle", { cx: you.x, cy: you.y, r: 11, "class": "halo" }, gSt);
      mk("circle", { cx: you.x, cy: you.y, r: 11, "class": "you", stroke: "#fff", "stroke-width": 3 }, gSt);
    }
    // filters
    var filters = $("#filters");
    data.lines.forEach(function (l) {
      var b = document.createElement("button");
      b.className = "f"; b.setAttribute("aria-pressed", "true"); b.style.setProperty("--c", l.color);
      b.innerHTML = "<i></i>" + (english ? (l.ref === "4M" ? "Line 4 branch" : "Line " + l.ref) : l.ref.length === 1 ? "خط " + fa(l.ref) : l.ref === "4M" ? "خط ۴ فرعی" : l.ref);
      b.onclick = function () {
        var on = b.getAttribute("aria-pressed") !== "true";
        b.setAttribute("aria-pressed", on); paths[l.id].classList.toggle("dim", !on);
        trains.forEach(function (t) { if (t.line === l.id) t.el.style.display = on ? "" : "none"; });
      };
      filters.appendChild(b);
    });
    // trains: two per line, only while the map is on screen
    var trains = [];
    data.lines.forEach(function (l) {
      var p = paths[l.id]; if (reduce || !p._len) return;
      for (var k = 0; k < 2; k++) {
        var el = mk("circle", { r: 7, fill: l.color, "class": "tr" }, gTr); el.style.display = "none";
        trains.push({ line: l.id, el: el, p: p, t: (k * .5 + Math.random() * .2) % 1, v: (0.016 + Math.random() * .01) * (k ? -1 : 1) });
      }
    });
    var raf = 0, last = 0, elapsed = 0;
    var frame = function (now) {
      var dt = Math.min(0.05, (now - last) / 1000); last = now;
      trains.forEach(function (t) {
        t.t += t.v * dt * 3; if (t.t > 1) t.t -= 1; if (t.t < 0) t.t += 1;
        var pt = t.p.getPointAtLength(t.t * t.p._len); t.el.setAttribute("cx", pt.x); t.el.setAttribute("cy", pt.y);
      });
      elapsed += dt;
      if (elapsed < 22) raf = requestAnimationFrame(frame);
    };
    var drawn = false;
    watch(host, function (vis) {
      if (vis && !drawn) {
        drawn = true;
        $$(".ln", svg).forEach(function (p) { p.style.strokeDashoffset = 0; });
        svg.classList.add("ready");
        setTimeout(function () { trains.forEach(function (t) { if (!t.p.classList.contains("dim")) t.el.style.display = ""; }); }, reduce ? 0 : 1800);
      }
      cancelAnimationFrame(raf);
      if (vis && !reduce && elapsed < 22) { last = performance.now(); raf = requestAnimationFrame(frame); }
    });
    $("#map-count").textContent = fa(data.stationsShown);
  }

})();
