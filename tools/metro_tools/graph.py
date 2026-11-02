"""Station graph built from route_stop: adjacency, hop distance and paths along a route."""

import sqlite3
from collections import defaultdict, deque


class MetroGraph:
    def __init__(self, routes: dict[str, list[int]], passed: set[tuple[str, int]] = frozenset(),
                 line_of: dict[str, str] | None = None):
        self.routes = routes
        # (route_id, station) where trains do not stop
        self.passed = set(passed)
        self.line_of = line_of or {}
        self.adjacent: dict[int, set[int]] = defaultdict(set)
        for stations in routes.values():
            for a, b in zip(stations, stations[1:]):
                self.adjacent[a].add(b)
                self.adjacent[b].add(a)
        self._hops_cache: dict[int, dict[int, int]] = {}

    @classmethod
    def load(cls, conn: sqlite3.Connection) -> "MetroGraph":
        routes: dict[str, list[int]] = defaultdict(list)
        passed = set()
        for route_id, station, service in conn.execute(
                "SELECT route_id, station_id, service FROM route_stop ORDER BY route_id, seq"):
            routes[route_id].append(station)
            if not service:
                passed.add((route_id, station))
        line_of = dict(conn.execute("SELECT id, line_id FROM route"))
        return cls(dict(routes), passed, line_of)

    def stopping(self, route_id: str) -> list[int]:
        """Stations of a route where trains actually stop."""
        return [s for s in self.routes[route_id] if (route_id, s) not in self.passed]

    def routes_linking(self, a: int, b: int) -> set[str]:
        """Routes (directions) on which b is the next stop after a."""
        found = set()
        for route_id in self.routes:
            stops = self.stopping(route_id)
            if any((x, y) == (a, b) for x, y in zip(stops, stops[1:])):
                found.add(route_id)
        return found

    def lines_linking(self, a: int, b: int) -> set[str]:
        """Lines on which b is the next stop after a (in either direction)."""
        found = set()
        for route_id in self.routes:
            stops = self.stopping(route_id)
            for x, y in zip(stops, stops[1:]):
                if (x, y) == (a, b):
                    found.add(self.line_of.get(route_id, route_id))
        return found

    def hops(self, a: int, b: int) -> int | None:
        """Number of hops between two stations (None if unconnected)."""
        if a == b:
            return 0
        dist = self._hops_cache.get(a)
        if dist is None:
            dist = {a: 0}
            queue = deque([a])
            while queue:
                cur = queue.popleft()
                for nxt in self.adjacent[cur]:
                    if nxt not in dist:
                        dist[nxt] = dist[cur] + 1
                        queue.append(nxt)
            self._hops_cache[a] = dist
        return dist.get(b)

    def stations_between(self, a: int, c: int, count: int) -> list[int] | None:
        """The unique ordered list of `count` stations between a and c on one route.

        Returns None when no route has exactly `count` stops between them or when
        different routes disagree (ambiguous - better to label nothing).
        """
        found: set[tuple[int, ...]] = set()
        for route_id in self.routes:
            stations = self.stopping(route_id)      # a train only "stops" where it stops
            for i, s in enumerate(stations):
                if s != a:
                    continue
                j = i + count + 1
                if j < len(stations) and stations[j] == c:
                    found.add(tuple(stations[i + 1:j]))
        if len(found) != 1:
            return None
        return list(found.pop())
