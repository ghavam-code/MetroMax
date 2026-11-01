"""Station graph built from route_stop: adjacency, hop distance and paths along a route."""

import sqlite3
from collections import defaultdict, deque


class MetroGraph:
    def __init__(self, routes: dict[str, list[int]]):
        self.routes = routes
        self.adjacent: dict[int, set[int]] = defaultdict(set)
        for stations in routes.values():
            for a, b in zip(stations, stations[1:]):
                self.adjacent[a].add(b)
                self.adjacent[b].add(a)
        self._hops_cache: dict[int, dict[int, int]] = {}

    @classmethod
    def load(cls, conn: sqlite3.Connection) -> "MetroGraph":
        routes: dict[str, list[int]] = defaultdict(list)
        for row in conn.execute("SELECT route_id, station_id FROM route_stop ORDER BY route_id, seq"):
            routes[row[0]].append(row[1])
        return cls(dict(routes))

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
        for stations in self.routes.values():
            for i, s in enumerate(stations):
                if s != a:
                    continue
                j = i + count + 1
                if j < len(stations) and stations[j] == c:
                    found.add(tuple(stations[i + 1:j]))
        if len(found) != 1:
            return None
        return list(found.pop())
