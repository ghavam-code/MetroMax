/* One playback per example. Its clock advances only while the example is visible. */
(function () {
  "use strict";

  var motion = window.matchMedia("(prefers-reduced-motion: reduce)");
  if (motion.matches || !("IntersectionObserver" in window)) return;

  var previews = Array.from(document.querySelectorAll("[data-simulation]"));
  if (!previews.length) return;

  function prepare(preview) {
    var cues = Array.from(preview.querySelectorAll("[data-at]")).map(function (element) {
      return {
        element: element,
        start: Number(element.dataset.at),
        end: element.hasAttribute("data-until") ? Number(element.dataset.until) : Infinity
      };
    });
    var marks = cues.flatMap(function (cue) { return [cue.start, cue.end]; })
      .filter(Number.isFinite).sort(function (first, second) { return first - second; });
    var elapsed = 0;
    var startedAt = null;
    var timeout = null;
    var inView = false;
    var finished = false;

    function render(time) {
      cues.forEach(function (cue) {
        cue.element.classList.toggle("sim-pending", time < cue.start);
        cue.element.classList.toggle("sim-current", time >= cue.start && time < cue.end);
      });
    }

    function finish() {
      clearTimeout(timeout);
      startedAt = null;
      finished = true;
      render(Infinity);
      preview.classList.remove("sim-playing");
    }

    function update() {
      var time = elapsed + (performance.now() - startedAt);
      var next = marks.find(function (mark) { return mark > time; });
      if (next === undefined) {
        finish();
        return;
      }
      render(time);
      timeout = setTimeout(update, next - time);
    }

    function sync() {
      if (finished) return;
      if (motion.matches) {
        finish();
        return;
      }
      if (inView && !document.hidden) {
        if (startedAt !== null) return;
        startedAt = performance.now();
        update();
      } else if (startedAt !== null) {
        clearTimeout(timeout);
        elapsed += performance.now() - startedAt;
        startedAt = null;
      }
    }

    preview.classList.add("sim-playing");
    render(0);
    return {
      sync: sync,
      setVisibility: function (visible) {
        inView = visible;
        sync();
      }
    };
  }

  var playback = new Map(previews.map(function (preview) { return [preview, prepare(preview)]; }));
  var observer = new IntersectionObserver(function (entries) {
    entries.forEach(function (entry) {
      playback.get(entry.target).setVisibility(entry.isIntersecting && entry.intersectionRatio >= 0.25);
    });
  }, { threshold: 0.25 });
  playback.forEach(function (state, preview) { observer.observe(preview); });
  function syncPlayback() {
    playback.forEach(function (state) { state.sync(); });
  }
  document.addEventListener("visibilitychange", syncPlayback);
  if (motion.addEventListener) motion.addEventListener("change", syncPlayback);
})();
