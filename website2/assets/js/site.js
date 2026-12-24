(function () {
  var root = document.documentElement;
  var themeBtn = document.getElementById("theme");
  var menu = document.getElementById("menu");
  var drawer = document.getElementById("drawer");
  var hero = document.querySelector(".hero");
  var cityShots = Array.prototype.slice.call(document.querySelectorAll(".city-shot"));

  function isDark() {
    return root.dataset.theme === "dark";
  }

  function applyCityTheme() {
    var night = isDark();
    if (hero) {
      var src = night ? hero.getAttribute("data-night") : hero.getAttribute("data-day");
      if (src) hero.style.setProperty("--hero-img", "url('" + src + "')");
    }
    cityShots.forEach(function (img) {
      var src = night ? img.getAttribute("data-night") : img.getAttribute("data-day");
      if (src) img.src = src;
    });
  }

  function paint() {
    themeBtn.textContent = isDark() ? "روشن" : "تاریک";
    applyCityTheme();
  }

  themeBtn.addEventListener("click", function () {
    root.dataset.theme = isDark() ? "light" : "dark";
    try { localStorage.setItem("metromax-theme", root.dataset.theme); } catch (e) {}
    paint();
  });
  try {
    var saved = localStorage.getItem("metromax-theme");
    if (saved === "dark" || saved === "light") root.dataset.theme = saved;
  } catch (e) {}
  paint();

  menu.addEventListener("click", function () {
    var open = !drawer.classList.contains("open");
    drawer.classList.toggle("open", open);
    menu.setAttribute("aria-expanded", String(open));
  });
  drawer.addEventListener("click", function () {
    drawer.classList.remove("open");
    menu.setAttribute("aria-expanded", "false");
  });

  var steps = Array.prototype.slice.call(document.querySelectorAll(".step"));
  var screens = Array.prototype.slice.call(document.querySelectorAll("[data-scr]"));
  function show(i) {
    steps.forEach(function (el, n) { el.classList.toggle("on", n === i); });
    screens.forEach(function (el) {
      el.classList.toggle("on", Number(el.getAttribute("data-scr")) === i);
    });
  }
  steps.forEach(function (el) {
    el.addEventListener("click", function () {
      show(Number(el.getAttribute("data-step")));
    });
  });
})();
