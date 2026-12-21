/* Draws a metro map from window.METRO_MAP, with filters, pan, zoom and placed labels. */
(function () {
  "use strict";
  var geo = window.METRO_MAP;
  var host = document.getElementById("map");
  if (!geo || !host) return;
  var style = "geo";
  try { style = sessionStorage.getItem("metromax-map-style") || "geo"; } catch (error) { style = "geo"; }
  var data = style === "schematic" && geo.schematic ? geo.schematic : geo;

  var light = navigator.hardwareConcurrency <= 4 || navigator.deviceMemory <= 4 ||
    (navigator.connection && navigator.connection.saveData);
  var moveInterval = 1000 / (light ? 20 : 30);
  var reduce = light || window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var english = document.documentElement.lang === "en";
  var fa = function (n) {
    return english ? String(n) : String(n).replace(/\d/g, function (d) { return "۰۱۲۳۴۵۶۷۸۹"[d]; });
  };
  var NS = "http://www.w3.org/2000/svg";
  var mk = function (tag, attrs, parent) {
    var el = document.createElementNS(NS, tag);
    for (var key in attrs) el.setAttribute(key, attrs[key]);
    if (parent) parent.appendChild(el);
    return el;
  };

  var svg = mk("svg", {
    viewBox: "0 0 " + data.w + " " + data.h,
    "class": "map-svg",
    role: "img",
    "aria-label": host.getAttribute("data-label") || (english ? "Metro map" : "نقشهٔ مترو")
  }, host);
  svg.style.aspectRatio = data.w + " / " + data.h;
  var gRoads = mk("g", { "class": "roads" }, svg);
  var gPlaces = mk("g", { "class": "places" }, svg);
  var gLines = mk("g", {}, svg);
  var gSt = mk("g", {}, svg);
  var gLbl = mk("g", {}, svg);
  var gTr = mk("g", {}, svg);
  var paths = {};
  var stations = [];
  var labels = [];

  (data.roads || []).forEach(function (road) {
    mk("path", { d: road.d, "class": "rd rd" + road.k }, gRoads);
  });
  (data.places || []).forEach(function (place) {
    var text = mk("text", { x: place.x, y: place.y, "class": "pl", "text-anchor": "middle" }, gPlaces);
    text.textContent = place.n;
  });
  data.lines.forEach(function (line, index) {
    var path = mk("path", { d: line.d, "class": "ln", stroke: line.color, "data-line": line.id }, gLines);
    var len = path.getTotalLength();
    path._len = len;
    path.style.strokeDasharray = len;
    path.style.strokeDashoffset = reduce ? 0 : len;
    path.style.transition = reduce ? "none" : "stroke-dashoffset 2.2s cubic-bezier(.4,.1,.2,1) " + (index * 0.18) + "s, opacity .35s";
    paths[line.id] = path;
  });
  data.dots.forEach(function (dot) {
    var circle = mk("circle", {
      cx: dot[0], cy: dot[1], r: dot[2] ? 8 : 5.5,
      "class": "st" + (dot[2] ? " hub" : "")
    }, gSt);
    stations.push({ el: circle, x: dot[0], y: dot[1], r: dot[2] ? 8 : 5.5, lines: dot[3] || [] });
  });
  (data.names || []).forEach(function (name) {
    var text = mk("text", {
      x: name.x,
      y: name.y,
      "class": "lbl",
      direction: "ltr",
      "text-anchor": "start"
    }, gLbl);
    text.textContent = name.n;
    var hub = stations.some(function (station) {
      return station.x === name.x && station.y === name.y && station.lines.length > 1;
    });
    labels.push({ el: text, x: name.x, y: name.y, hub: hub, lines: name.lines || [] });
  });

  var filters = document.getElementById("filters");
  var trains = [];
  var hidden = {};

  function visible(lines) {
    if (!lines.length) return true;
    return lines.some(function (id) { return !hidden[id]; });
  }

  function overlaps(a, b) {
    return !(a.x + a.w < b.x || b.x + b.w < a.x || a.y + a.h < b.y || b.y + b.h < a.y);
  }

  var scale = 1;
  function units(px) { return px / scale; }

  function measureScale() {
    var ctm = svg.getScreenCTM();
    scale = ctm ? Math.hypot(ctm.a, ctm.b) : 0;
    if (!scale) {
      var box = svg.getBoundingClientRect();
      scale = Math.min(box.width / Math.max(view.w, 1), box.height / Math.max(view.h, 1));
    }
    scale = Math.max(scale, 0.001);
  }

  function syncAppearance() {
    measureScale();
    var stroke = units(3.4);
    var dot = units(3.6);
    var hub = units(4.8);
    var ring = units(1.8);
    Array.prototype.forEach.call(svg.querySelectorAll(".rd"), function (road) {
      var kind = road.classList.contains("rd0") ? 1.3 : road.classList.contains("rd1") ? 0.9 : 0.7;
      road.style.strokeWidth = units(kind);
    });
    var shownPlaces = 0;
    Array.prototype.forEach.call(svg.querySelectorAll(".pl"), function (place) {
      place.style.fontSize = units(11) + "px";
      var x = Number(place.getAttribute("x"));
      var y = Number(place.getAttribute("y"));
      var inside = x >= view.x && x <= view.x + view.w && y >= view.y && y <= view.y + view.h;
      var show = inside && shownPlaces < 18 && view.w < home.w * 0.95;
      place.classList.toggle("show", show);
      if (show) shownPlaces++;
    });
    data.lines.forEach(function (line) {
      paths[line.id].style.strokeWidth = stroke;
    });
    stations.forEach(function (station) {
      station.r = station.lines.length > 1 ? hub : dot;
      station.el.setAttribute("r", station.r);
      station.el.style.strokeWidth = ring;
    });
  }

  function layoutLabels() {
    var zoom = home.w / Math.max(view.w, 1);
    var font = units(Math.min(16, (english ? 12 : 13) + Math.max(0, zoom - 1) * 0.8));
    var gap = units(5);
    var occupied = [];
    var ordered = labels.slice().sort(function (a, b) {
      return (b.hub - a.hub) || (a.el.textContent.length - b.el.textContent.length);
    });
    // Batch SVG writes before measuring. Anchor candidates use the same text metrics.
    var pad = units(10);
    var candidates = ordered.filter(function (label) {
      var inside = label.x >= view.x && label.x <= view.x + view.w &&
        label.y >= view.y && label.y <= view.y + view.h;
      label.el.classList.toggle("crowded", !inside);
      if (inside) label.el.style.fontSize = font + "px";
      return inside;
    });
    candidates.forEach(function (label) {
      var box = label.el.getBBox();
      label.width = box.width;
      label.height = box.height;
      label.top = box.y - Number(label.el.getAttribute("y"));
    });
    candidates.forEach(function (label) {
      if (!visible(label.lines)) {
        label.el.classList.add("dim");
        label.el.classList.remove("crowded");
        return;
      }
      label.el.classList.remove("dim");
      label.el.classList.remove("crowded");
      var r = units(label.hub ? 4.8 : 3.6);
      var inward = label.x > data.w / 2 ? -1 : 1;
      var spots = [
        [inward > 0 ? "start" : "end", label.x + inward * (r + gap), label.y + font * 0.35],
        [inward > 0 ? "end" : "start", label.x - inward * (r + gap), label.y + font * 0.35],
        ["middle", label.x, label.y - r - gap],
        ["middle", label.x, label.y + r + gap + font],
        ["start", label.x + r + gap, label.y - r - gap * 0.2],
        ["end", label.x - r - gap, label.y - r - gap * 0.2],
        ["start", label.x + r + gap, label.y + r + font],
        ["end", label.x - r - gap, label.y + r + font],
        ["middle", label.x, label.y - r - gap - font],
        ["middle", label.x, label.y + r + gap + font * 2],
        ["start", label.x + r + gap * 2.4, label.y + font * 0.35],
        ["end", label.x - r - gap * 2.4, label.y + font * 0.35]
      ];
      var placed = false;
      for (var i = 0; i < spots.length; i++) {
        var anchor = spots[i][0];
        var box = {
          x: spots[i][1] - (anchor === "start" ? 0 : anchor === "end" ? label.width : label.width / 2),
          y: spots[i][2] + label.top, width: label.width, height: label.height
        };
        var rect = { x: box.x - 1, y: box.y - 1, w: box.width + 2, h: box.height + 2 };
        var inside = box.x >= view.x + pad && box.y >= view.y + pad &&
          box.x + box.width <= view.x + view.w - pad &&
          box.y + box.height <= view.y + view.h - pad;
        if (inside && !occupied.some(function (other) { return overlaps(rect, other); })) {
          label.el.setAttribute("text-anchor", anchor);
          label.el.setAttribute("x", spots[i][1]);
          label.el.setAttribute("y", spots[i][2]);
          occupied.push(rect);
          placed = true;
          break;
        }
      }
      if (!placed) label.el.classList.add("crowded");
    });
  }

  function refresh() {
    data.lines.forEach(function (line) {
      paths[line.id].classList.toggle("dim", !!hidden[line.id]);
    });
    stations.forEach(function (station) {
      station.el.classList.toggle("dim", !visible(station.lines));
    });
    trains.forEach(function (train) {
      train.el.style.display = hidden[train.line] ? "none" : "";
    });
    layoutLabels();
  }

  data.lines.forEach(function (line) {
    if (filters) {
      var button = document.createElement("button");
      button.className = "f";
      button.type = "button";
      button.setAttribute("aria-pressed", "true");
      button.setAttribute("data-line", line.id);
      button.style.setProperty("--c", line.color);
      button.innerHTML = "<i></i>" + (english ? line.nameEn : line.nameFa);
      button.onclick = function () {
        var on = button.getAttribute("aria-pressed") !== "true";
        button.setAttribute("aria-pressed", on);
        hidden[line.id] = !on;
        refresh();
      };
      filters.appendChild(button);
    }
    var path = paths[line.id];
    if (reduce || !path._len) return;
    for (var i = 0; i < 2; i++) {
      var arrow = mk("polygon", {
        points: "11,0 -7.5,8 -3.2,0 -7.5,-8",
        fill: line.color,
        "class": "tr"
      }, gTr);
      arrow.style.display = "none";
      trains.push({
        line: line.id,
        el: arrow,
        p: path,
        t: (i * 0.5 + Math.random() * 0.2) % 1,
        v: (0.016 + Math.random() * 0.01) * (i ? -1 : 1)
      });
    }
  });

  var home = data.focus || { x: 0, y: 0, w: data.w, h: data.h };
  var view = { x: home.x, y: home.y, w: home.w, h: home.h };
  var minW = home.w / 8;
  var maxW = Math.max(data.w, home.w) * 1.08;

  function clamp() {
    view.w = Math.min(maxW, Math.max(minW, view.w));
    view.h = view.w * (data.h / data.w);
    var marginX = view.w * 0.18;
    var marginY = view.h * 0.18;
    view.x = Math.min(data.w - view.w + marginX, Math.max(-marginX, view.x));
    view.y = Math.min(data.h - view.h + marginY, Math.max(-marginY, view.y));
  }

  // Only the moving rails and stops are rasterized. Text stays in the SVG above them.
  var raster = document.createElement("canvas");
  var ctx = window.Path2D && raster.getContext("2d");
  var tracks = [];
  if (ctx) {
    host.style.position = "relative";
    svg.style.position = "relative";
    raster.style.cssText = "position:absolute;inset:0;width:100%;height:100%;pointer-events:none";
    raster.hidden = true;
    raster.setAttribute("aria-hidden", "true");
    host.insertBefore(raster, svg);
    tracks = data.lines.map(function (line) {
      return {id: line.id, path: new Path2D(line.d)};
    });
  }

  function beginRaster() {
    var ratio = light ? 0.75 : 1;
    raster.width = Math.max(1, Math.round(svg.clientWidth * ratio));
    raster.height = Math.max(1, Math.round(svg.clientHeight * ratio));
    tracks.forEach(function (track) {
      track.stroke = getComputedStyle(paths[track.id]).stroke;
    });
    var theme = getComputedStyle(host);
    ctx.fillStyle = theme.getPropertyValue("--map-surface").trim();
    ctx.strokeStyle = theme.getPropertyValue("--map-station").trim();
  }

  function paintRaster() {
    var sx = raster.width / view.w;
    var sy = raster.height / view.h;
    ctx.setTransform(sx, 0, 0, sy, -view.x * sx, -view.y * sy);
    ctx.clearRect(view.x - 1, view.y - 1, view.w + 2, view.h + 2);
    ctx.save();
    ctx.lineWidth = units(3.4);
    ctx.lineJoin = ctx.lineCap = "round";
    tracks.forEach(function (track) {
      if (hidden[track.id]) return;
      ctx.strokeStyle = track.stroke;
      ctx.stroke(track.path);
    });
    ctx.restore();
    ctx.lineWidth = units(1.8);
    ctx.beginPath();
    stations.forEach(function (stop) {
      if (!visible(stop.lines)) return;
      ctx.moveTo(stop.x + stop.r, stop.y);
      ctx.arc(stop.x, stop.y, stop.r, 0, 2 * Math.PI);
    });
    ctx.fill();
    ctx.stroke();
    raster.hidden = false;
    gLines.style.display = gSt.style.display = "none";
  }

  var moving = false;
  var pending = 0;
  var settleTimer = 0;
  var lastMove = 0;

  // Keep the vector layer sharp at rest. Skip expensive background detail during gestures.
  function preview() {
    clamp();
    if (!moving) {
      if (ctx) beginRaster();
      moving = true;
      gRoads.style.display = "none";
      gPlaces.style.display = "none";
      gTr.style.display = "none";
      svg.setAttribute("shape-rendering", "optimizeSpeed");
    }
    if (!pending) pending = requestAnimationFrame(paintMove);
  }

  function paintMove(now) {
    if (now - lastMove < moveInterval - 1) {
      pending = requestAnimationFrame(paintMove);
      return;
    }
    pending = 0;
    lastMove = now;
    if (ctx) paintRaster();
    svg.setAttribute("viewBox", [view.x, view.y, view.w, view.h].join(" "));
  }

  function apply() {
    clearTimeout(settleTimer);
    cancelAnimationFrame(pending);
    pending = 0;
    moving = false;
    raster.hidden = true;
    gLines.style.display = gSt.style.display = "";
    gRoads.style.display = gPlaces.style.display = gTr.style.display = "";
    svg.removeAttribute("shape-rendering");
    clamp();
    svg.setAttribute("viewBox", view.x + " " + view.y + " " + view.w + " " + view.h);
    svg.style.aspectRatio = data.w + " / " + data.h;
    syncAppearance();
    layoutLabels();
    trains.forEach(place);
  }

  function zoomAt(factor, cx, cy) {
    var next = view.w * factor;
    var ratioX = (cx - view.x) / view.w;
    var ratioY = (cy - view.y) / view.h;
    view.w = next;
    view.h = next * (data.h / data.w);
    view.x = cx - ratioX * view.w;
    view.y = cy - ratioY * view.h;
    preview();
    clearTimeout(settleTimer);
    settleTimer = setTimeout(apply, 130);
  }

  function point(event) {
    var box = svg.getBoundingClientRect();
    return {
      x: view.x + (event.clientX - box.left) / box.width * view.w,
      y: view.y + (event.clientY - box.top) / box.height * view.h
    };
  }

  var drag = null;
  svg.addEventListener("pointerdown", function (event) {
    svg.setPointerCapture(event.pointerId);
    drag = { box: svg.getBoundingClientRect(), id: event.pointerId, x: event.clientX, y: event.clientY, vx: view.x, vy: view.y };
    host.classList.add("dragging");
  });
  svg.addEventListener("pointermove", function (event) {
    if (!drag || drag.id !== event.pointerId) return;
    var box = drag.box;
    view.x = drag.vx - (event.clientX - drag.x) / box.width * view.w;
    view.y = drag.vy - (event.clientY - drag.y) / box.height * view.h;
    preview();
  });
  function endDrag(event) {
    if (!drag || drag.id !== event.pointerId) return;
    if (moving) apply();
    drag = null;
    host.classList.remove("dragging");
  }
  svg.addEventListener("pointerup", endDrag);
  svg.addEventListener("pointercancel", endDrag);
  svg.addEventListener("lostpointercapture", endDrag);
  svg.addEventListener("wheel", function (event) {
    event.preventDefault();
    var at = point(event);
    zoomAt(event.deltaY > 0 ? 1.12 : 0.88, at.x, at.y);
  }, { passive: false });

  var tools = document.createElement("div");
  tools.className = "map-tools";
  [["+", 0.82], ["−", 1.18]].forEach(function (item) {
    var button = document.createElement("button");
    button.type = "button";
    button.textContent = item[0];
    button.setAttribute("aria-label", item[0] === "+" ? (english ? "Zoom in" : "بزرگ‌نمایی") : (english ? "Zoom out" : "کوچک‌نمایی"));
    button.onclick = function () {
      zoomAt(item[1], view.x + view.w / 2, view.y + view.h / 2);
    };
    tools.appendChild(button);
  });
  host.parentNode.appendChild(tools);
  if (geo.schematic) {
    var styles = document.createElement("div");
    styles.className = "map-style";
    [["geo", english ? "Geographic" : "جغرافیایی"], ["schematic", english ? "Schematic" : "شماتیک"]].forEach(function (item) {
      var button = document.createElement("button");
      button.type = "button";
      button.textContent = item[1];
      button.setAttribute("aria-pressed", style === item[0] || (item[0] === "geo" && style !== "schematic") ? "true" : "false");
      button.onclick = function () {
        try { sessionStorage.setItem("metromax-map-style", item[0]); } catch (error) { console.warn(error); }
        location.reload();
      };
      styles.appendChild(button);
    });
    host.parentNode.appendChild(styles);
  }
  apply();
  window.addEventListener("resize", function () {
    syncAppearance();
    layoutLabels();
  });
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(function () {
    syncAppearance();
    layoutLabels();
  });

  function place(train) {
    var len = train.p._len;
    var at = train.t * len;
    var pointOn = train.p.getPointAtLength(at);
    var ahead = train.p.getPointAtLength(Math.max(0, Math.min(len, at + (train.v >= 0 ? 3 : -3))));
    var angle = Math.atan2(ahead.y - pointOn.y, ahead.x - pointOn.x) * 180 / Math.PI;
    var scale = units(0.72);
    train.el.setAttribute("transform", "translate(" + pointOn.x + " " + pointOn.y + ") rotate(" + angle + ") scale(" + scale + ")");
  }

  var raf = 0;
  var last = 0;
  var elapsed = 0;
  function frame(now) {
    raf = 0;
    if (moving || now - last < 1000 / 15) {
      if (moving) last = now;
      raf = requestAnimationFrame(frame);
      return;
    }
    var dt = Math.min(0.15, (now - last) / 1000);
    last = now;
    trains.forEach(function (train) {
      train.t += train.v * dt * 3;
      if (train.t > 1) train.t -= 1;
      if (train.t < 0) train.t += 1;
      place(train);
    });
    elapsed += dt;
    if (elapsed < 22) raf = requestAnimationFrame(frame);
  }

  var drawn = false;
  function start() {
    if (drawn) return;
    drawn = true;
    Array.prototype.forEach.call(svg.querySelectorAll(".ln"), function (path) {
      path.style.strokeDashoffset = 0;
    });
    svg.classList.add("ready");
    trains.forEach(function (train) {
      place(train);
      if (!hidden[train.line]) train.el.style.display = "";
    });
    if (!reduce) {
      last = performance.now();
      raf = requestAnimationFrame(frame);
    }
  }

  if ("IntersectionObserver" in window) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) start();
        if (!entry.isIntersecting) { cancelAnimationFrame(raf); raf = 0; }
        else if (!raf && !reduce && elapsed < 22) {
          last = performance.now();
          raf = requestAnimationFrame(frame);
        }
      });
    }, { threshold: 0.15 });
    io.observe(host);
  } else {
    start();
  }

  var count = document.getElementById("map-count");
  if (count) count.textContent = fa(data.stationsShown);
})();
