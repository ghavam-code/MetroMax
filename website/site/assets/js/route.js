/* Station-and-line graph. A transfer is a separate edge, so one platform change is counted once. */
(function (root) {
  "use strict";

  function normalize(text) {
    return String(text || "")
      .replace(/[يى]/g, "ی")
      .replace(/ك/g, "ک")
      .replace(/[۰-۹]/g, function (d) { return "۰۱۲۳۴۵۶۷۸۹".indexOf(d); })
      .replace(/[٠-٩]/g, function (d) { return "٠١٢٣٤٥٦٧٨٩".indexOf(d); })
      .replace(/[\u064B-\u065F\u0670]/g, "")
      .replace(/\u200c/g, "")
      .replace(/\s+/g, " ")
      .trim()
      .toLowerCase();
  }

  function stationId(name, network) {
    var key = normalize(name);
    var aliases = (network && network.aliases) || {};
    Object.keys(aliases).forEach(function (alias) {
      if (normalize(alias) === key) key = normalize(aliases[alias]);
    });
    return key;
  }

  // Network files are immutable for the lifetime of a page.
  var graphs = new WeakMap();
  function build(network) {
    if (graphs.has(network)) return graphs.get(network);
    var stations = Object.create(null);
    var lines = {};
    (network.lines || []).forEach(function (line) {
      lines[line.id] = line;
      line.stations.forEach(function (name, index) {
        var id = stationId(name, network);
        if (!stations[id]) stations[id] = {id: id, name: name, lines: []};
        if (stations[id].lines.indexOf(line.id) < 0) stations[id].lines.push(line.id);
        stations[id][line.id] = index;
      });
    });
    var graph = {network: network, stations: stations, lines: lines};
    graph.ids = Object.create(null);
    Object.keys(lines).forEach(function (key) {
      graph.ids[key] = lines[key].stations.map(function (name) { return stationId(name, network); });
    });
    graphs.set(network, graph);
    return graph;
  }

  function neighbors(graph, node) {
    var line = graph.lines[node.line];
    var index = graph.stations[node.station][node.line];
    var out = [];
    if (index > 0) out.push({station: graph.ids[node.line][index - 1], line: node.line, ride: true});
    if (index < line.stations.length - 1) out.push({station: graph.ids[node.line][index + 1], line: node.line, ride: true});
    graph.stations[node.station].lines.forEach(function (other) {
      if (other !== node.line) out.push({station: node.station, line: other, ride: false});
    });
    return out;
  }

  function plan(network, fromName, toName) {
    var graph = build(network);
    var from = stationId(fromName, network);
    var to = stationId(toName, network);
    if (!graph.stations[from] || !graph.stations[to]) return {ok: false, reason: "unknown"};
    if (from === to) return {ok: true, same: true, stations: [graph.stations[from].name], transfers: 0, legs: []};
    var start = graph.stations[from].lines.map(function (line) { return {station: from, line: line}; });
    var best = {};
    var prev = {};
    var open = [];
    var settled = {};
    start.forEach(function (node) {
      var key = node.station + "|" + node.line;
      best[key] = 0;
      open.push(node);
    });
    var transferCost = network.transferCost || 3;
    while (open.length) {
      var bestIndex = 0;
      for (var i = 1; i < open.length; i++) {
        if (best[open[i].station + "|" + open[i].line] < best[open[bestIndex].station + "|" + open[bestIndex].line]) bestIndex = i;
      }
      var node = open.splice(bestIndex, 1)[0];
      var key = node.station + "|" + node.line;
      if (settled[key]) continue;
      settled[key] = true;
      neighbors(graph, node).forEach(function (next) {
        var nextKey = next.station + "|" + next.line;
        var cost = best[key] + (next.ride ? 1 : transferCost);
        if (best[nextKey] === undefined || cost < best[nextKey]) {
          best[nextKey] = cost;
          prev[nextKey] = {station: node.station, line: node.line, ride: next.ride};
          open.push({station: next.station, line: next.line});
        }
      });
    }
    var end = null;
    graph.stations[to].lines.forEach(function (line) {
      var key = to + "|" + line;
      if (best[key] !== undefined && (end === null || best[key] < best[end])) end = key;
    });
    if (!end) return {ok: false, reason: "nopath"};
    var path = [];
    var cursor = end;
    while (cursor) {
      var parts = cursor.split("|");
      path.push({station: parts[0], line: parts[1]});
      var step = prev[cursor];
      cursor = step ? step.station + "|" + step.line : null;
    }
    path.reverse();
    var legs = [];
    path.forEach(function (node) {
      var last = legs[legs.length - 1];
      if (!last || last.line !== node.line) {
        legs.push({line: node.line, stations: [node.station]});
      } else if (last.stations[last.stations.length - 1] !== node.station) {
        last.stations.push(node.station);
      }
    });
    var names = [];
    path.forEach(function (node) {
      var name = graph.stations[node.station].name;
      if (names[names.length - 1] !== name) names.push(name);
    });
    legs.forEach(function (leg) {
      var line = graph.lines[leg.line];
      var first = graph.stations[leg.stations[0]][leg.line];
      var lastIndex = graph.stations[leg.stations[leg.stations.length - 1]][leg.line];
      leg.towards = lastIndex >= first ? line.stations[line.stations.length - 1] : line.stations[0];
      leg.nameFa = line.nameFa;
      leg.nameEn = line.nameEn;
      leg.color = line.color;
      leg.names = leg.stations.map(function (id) { return graph.stations[id].name; });
      leg.stops = Math.max(0, leg.names.length - 1);
    });
    return {
      ok: true,
      same: false,
      stations: names,
      stationCount: names.length,
      stops: Math.max(0, names.length - 1),
      transfers: Math.max(0, legs.length - 1),
      legs: legs
    };
  }

  function search(network, query) {
    var graph = build(network);
    var needle = normalize(query);
    return Object.keys(graph.stations).map(function (id) { return graph.stations[id]; })
      .filter(function (station) {
        if (!needle) return true;
        if (normalize(station.name).indexOf(needle) >= 0) return true;
        return Object.keys(network.aliases || {}).some(function (alias) {
          return normalize(network.aliases[alias]) === station.id && normalize(alias).indexOf(needle) >= 0;
        });
      })
      .sort(function (a, b) { return a.name.localeCompare(b.name, "fa"); });
  }

  var api = {normalize: normalize, plan: plan, search: search, build: build};
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  root.MetroRoute = api;
})(typeof window !== "undefined" ? window : globalThis);
