/* Offline routing form: city, origin and destination stay on this page. */
(function () {
  "use strict";
  var form = document.getElementById("route-form");
  if (!form || !window.MetroRoute) return;

  var english = document.documentElement.lang === "en";
  var city = document.getElementById("route-city");
  var from = document.getElementById("route-from");
  var to = document.getElementById("route-to");
  var result = document.getElementById("route-result");
  var list = document.getElementById("station-list");
  var cache = {};
  var text = english ? {
    unknown: "That station is not in the selected network.",
    nopath: "No route was found between these two stations.",
    same: "Origin and destination are the same station.",
    load: "The station list for this city could not be loaded.",
    fail: "The route could not be calculated. Load the city list again.",
    summary: "Suggested route",
    origin: "Origin",
    destination: "Destination",
    stations: "Stations",
    stops: "Stops",
    transfers: "Line changes",
    board: "Board toward",
    after: "Leave after",
    stopsWord: "stops, leave at",
    change: "Change lines at"
  } : {
    unknown: "این ایستگاه در شبکهٔ انتخاب‌شده نیست.",
    nopath: "مسیری میان این دو ایستگاه پیدا نشد.",
    same: "مبدأ و مقصد یکی است.",
    load: "فهرست این شهر بارگیری نشد.",
    fail: "مسیریابی انجام نشد. فهرست شهر را دوباره بارگیری کنید.",
    summary: "مسیر پیشنهادی",
    origin: "مبدأ",
    destination: "مقصد",
    stations: "تعداد ایستگاه",
    stops: "تعداد توقف",
    transfers: "تعویض خط",
    board: "سوار شوید به سمت",
    after: "پس از",
    stopsWord: "توقف، در",
    change: "در این ایستگاه خط را عوض کنید"
  };

  function fa(value) {
    return english ? String(value) : String(value).replace(/\d/g, function (digit) {
      return "۰۱۲۳۴۵۶۷۸۹"[digit];
    });
  }

  function load(id) {
    if (cache[id]) return Promise.resolve(cache[id]);
    var version = window.METROMAX_ASSET_VERSION ? "?v=" + window.METROMAX_ASSET_VERSION : "";
    return fetch("/assets/data/" + id + ".json" + version).then(function (response) {
      if (!response.ok) throw new Error("network");
      return response.json();
    }).then(function (data) {
      cache[id] = data;
      return data;
    });
  }

  function fill(data) {
    var names = window.MetroRoute.search(data, "").map(function (station) { return station.name; });
    list.innerHTML = "";
    names.forEach(function (name) {
      var option = document.createElement("option");
      option.value = name;
      list.appendChild(option);
    });
  }

  function lineName(leg) {
    return english ? (leg.nameEn || leg.nameFa) : leg.nameFa;
  }

  function showMessage(message) {
    result.hidden = false;
    result.replaceChildren();
    var paragraph = document.createElement("p");
    paragraph.textContent = message;
    result.appendChild(paragraph);
  }

  function show(plan) {
    result.hidden = false;
    result.replaceChildren();
    if (!plan.ok) {
      showMessage(plan.reason === "unknown" ? text.unknown : text.nopath);
      return;
    }
    if (plan.same) {
      showMessage(text.same);
      return;
    }
    var heading = document.createElement("h3");
    heading.textContent = text.summary;
    result.appendChild(heading);
    var summary = document.createElement("p");
    summary.textContent = text.origin + ": " + plan.stations[0] + " · " + text.destination + ": " + plan.stations[plan.stations.length - 1];
    result.appendChild(summary);
    var counts = document.createElement("p");
    counts.textContent = text.stations + ": " + fa(plan.stationCount) + " · " + text.stops + ": " + fa(plan.stops) + " · " + text.transfers + ": " + fa(plan.transfers);
    result.appendChild(counts);
    plan.legs.forEach(function (leg, index) {
      var block = document.createElement("section");
      block.className = "route-leg";
      block.style.setProperty("--line", leg.color);
      var title = document.createElement("h3");
      title.textContent = lineName(leg);
      block.appendChild(title);
      var detail = document.createElement("p");
      detail.textContent = text.board + " " + leg.towards + ". " + text.after + " " + fa(leg.stops) + " " + text.stopsWord + " " + leg.names[leg.names.length - 1] + (english ? "." : " پیاده شوید.");
      block.appendChild(detail);
      var stations = document.createElement("ol");
      leg.names.forEach(function (name) {
        var item = document.createElement("li");
        item.textContent = name;
        stations.appendChild(item);
      });
      block.appendChild(stations);
      result.appendChild(block);
      if (index < plan.legs.length - 1) {
        var change = document.createElement("p");
        change.textContent = text.change + ": " + leg.names[leg.names.length - 1];
        result.appendChild(change);
      }
    });
  }

  var revision = 0;
  function invalidate() {
    revision++;
    result.hidden = true;
  }
  from.addEventListener("input", invalidate);
  to.addEventListener("input", invalidate);
  function refresh() {
    invalidate();
    list.replaceChildren();
    var id = city.value;
    return load(id).then(function (data) {
      if (city.value === id) fill(data);
    }).catch(function () {
      if (city.value === id) showMessage(text.load);
    });
  }

  city.addEventListener("change", function () {
    from.value = "";
    to.value = "";
    result.hidden = true;
    refresh().catch(function () { showMessage(text.load); });
  });
  document.getElementById("route-swap").addEventListener("click", function () {
    invalidate();
    var current = from.value;
    from.value = to.value;
    to.value = current;
  });
  form.addEventListener("submit", function (event) {
    event.preventDefault();
    var request = ++revision;
    load(city.value).then(function (data) {
      if (request === revision) show(window.MetroRoute.plan(data, from.value, to.value));
    }).catch(function () { if (request === revision) showMessage(text.fail); });
  });
  refresh().catch(function () { showMessage(text.load); });
})();
