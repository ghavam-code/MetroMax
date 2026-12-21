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
if (menuKey && navigation) {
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
}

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
  function onScroll() { if (bar) bar.classList.toggle("solid", window.scrollY > 40); }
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

})();
