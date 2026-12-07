"""Turn labeled scans into cell -> station mappings, deciding which are trustworthy.

Rules (thresholds in config.PROMOTION):
  * evidence weight = label confidence x device weight (role / trust)
  * 'admin' evidence verifies a mapping on its own (your own survey phone)
  * otherwise a mapping needs several devices, on several days, with enough weight
  * a cell pointing at stations far apart in the network is a 'conflict' and is
    not shipped until one station clearly dominates
  * every 'user' device's trust is recomputed from how often it agreed with the
    final verified result, so persistent bad reporters fade out
Only 'verified' rows are exported to the app.
"""

import sqlite3
import time
from collections import defaultdict
from dataclasses import dataclass, field

from .config import PROMOTION, PromotionConfig
from .db import transaction
from .graph import MetroGraph

TEHRAN_OFFSET_S = 3 * 3600 + 1800


@dataclass
class Acc:
    weight: float = 0.0
    samples: int = 0
    devices: set = field(default_factory=set)
    days: set = field(default_factory=set)
    rsrp_sum: float = 0.0
    rsrp_n: int = 0
    authoritative: bool = False
    extra: dict = field(default_factory=dict)
    lines: dict = field(default_factory=dict)      # line -> samples labeled with it
    routes: dict = field(default_factory=dict)     # direction -> samples labeled with it
    route_sessions: dict = field(default_factory=dict)  # direction -> sessions it was seen in

    @staticmethod
    def _dominant(counts: dict, min_total: int = 3) -> str | None:
        total = sum(counts.values())
        if total < min_total:
            return None
        key, n = max(counts.items(), key=lambda kv: kv[1])
        return key if n / total >= 0.9 else None

    @property
    def platform_line(self) -> str | None:
        """The line whose platform this cell serves, when the evidence is clear."""
        return self._dominant(self.lines)

    @property
    def platform_route(self) -> str | None:
        """The direction whose platform this cell serves (side platforms), when clear.

        Cells heard in both directions (island platforms) never get one: a cell needs
        >= 90 % of its direction-labeled samples in a single direction, seen on at least two
        rides: on one ride the phone may camp on a cell that serves both platforms (Molavi,
        Nov 2026: sector 11 on one ride towards Ketab looked one-way, the next ride used it
        towards Takhti too).
        """
        route = self._dominant(self.routes, min_total=5)
        return route if route and len(self.route_sessions.get(route, ())) >= 2 else None

    def add(self, weight: float, device: str, t: int, rsrp: int | None, authoritative: bool) -> None:
        self.weight += weight
        self.samples += 1
        self.devices.add(device)
        self.days.add((t // 1000 + TEHRAN_OFFSET_S) // 86400)
        if rsrp is not None:
            self.rsrp_sum += rsrp
            self.rsrp_n += 1
        self.authoritative |= authoritative

    @property
    def rsrp_avg(self) -> float | None:
        return round(self.rsrp_sum / self.rsrp_n, 1) if self.rsrp_n else None


@dataclass
class PromoteStats:
    cells: dict = field(default_factory=lambda: defaultdict(int))
    neighbors: dict = field(default_factory=lambda: defaultdict(int))
    devices_updated: int = 0


def device_weight(role: str, trust: float, cfg: PromotionConfig) -> float:
    fixed = cfg.role_weight.get(role)
    return trust if fixed is None else fixed


def decide(per_station: dict[int, Acc], graph: MetroGraph, cfg: PromotionConfig,
           min_samples: int = 1) -> dict[int, tuple[str, float]]:
    """status and share for every station a single cell (or neighbour key) was seen at."""
    total = sum(a.weight for a in per_station.values())
    if total <= 0:
        return {s: ("rejected", 0.0) for s in per_station}
    shares = {s: a.weight / total for s, a in per_station.items()}
    dominant = max(shares, key=shares.get)
    significant = [s for s, sh in shares.items() if sh >= cfg.conflict_min_share]

    def too_far(a: int, b: int) -> bool:
        hops = graph.hops(a, b)
        return hops is None or hops > cfg.max_station_hops

    spread = any(too_far(dominant, s) for s in significant)
    out = {}
    for s, acc in per_station.items():
        share = shares[s]
        if share < cfg.reject_below_share:
            status = "rejected"
        elif too_far(dominant, s) or (spread and shares[dominant] < 0.8):
            status = "conflict"
        elif acc.samples < min_samples:
            # Even an admin's single glimpse of a neighbour (pci, arfcn) is not enough:
            # those keys repeat across the city.
            status = "candidate"
        elif acc.authoritative and acc.samples >= cfg.min_admin_samples:
            status = "verified"
        elif (len(acc.devices) >= cfg.min_devices and len(acc.days) >= cfg.min_days
              and acc.weight >= cfg.min_weight):
            status = "verified"
        else:
            status = "candidate"
        out[s] = (status, share)
    return out


def run(conn: sqlite3.Connection, cfg: PromotionConfig = PROMOTION) -> PromoteStats:
    from .brt import FIRST_STATION_ID
    graph = MetroGraph.load(conn)
    devices = {r[0]: (r[1], r[2]) for r in conn.execute("SELECT hash, role, trust FROM device")}

    serving: dict[tuple, dict[int, Acc]] = defaultdict(lambda: defaultdict(Acc))
    neighbor: dict[tuple, dict[int, Acc]] = defaultdict(lambda: defaultdict(Acc))
    # (device, cell key, station) pairs, to score devices afterwards
    claims: dict[str, set] = defaultdict(set)

    rows = conn.execute("""
        SELECT l.station_id, l.confidence, l.line_id, l.route_id, s.t, se.device_hash, se.id,
               c.mcc, c.mnc, c.rat, c.registered, c.cid, c.pci, c.arfcn, c.area_code, c.rsrp
        FROM label l
        JOIN scan s ON s.id = l.scan_id
        JOIN session se ON se.id = s.session_id
        JOIN scan_cell c ON c.scan_id = s.id
        WHERE l.station_id < ?
    """, (FIRST_STATION_ID,))  # never a BRT stop (owner, Dec 2026: street cells must not teach the metro)
    for (station, conf, line, route, t, dev, session, mcc, mnc, rat, registered, cid, pci, arfcn, area, rsrp) in rows:
        role, trust = devices.get(dev, ("user", 0.5))
        weight = conf * device_weight(role, trust, cfg)
        if weight <= 0:
            continue
        authoritative = role == "admin"
        if registered and cid is not None:
            key = (mcc, mnc, rat, cid)
            acc = serving[key][station]
            acc.add(weight, dev, t, rsrp, authoritative)
            acc.extra.update(area_code=area, pci=pci, arfcn=arfcn)
            if line:
                acc.lines[line] = acc.lines.get(line, 0) + 1
            if route:
                acc.routes[route] = acc.routes.get(route, 0) + 1
                acc.route_sessions.setdefault(route, set()).add(session)
            claims[dev].add((key, station))
        if pci is not None and arfcn is not None:
            neighbor[(mcc, mnc, rat, arfcn, pci)][station].add(weight, dev, t, rsrp, authoritative)

    # A cell only tells the direction if its station was seen in both directions of the
    # cell's own line: a cell heard on a one-way ride may just as well serve both platforms.
    line_of_route = dict(conn.execute("SELECT id, line_id FROM route"))
    station_routes: dict[tuple[int, str], set] = defaultdict(set)
    for per_station in serving.values():
        for station, acc in per_station.items():
            for route in acc.routes:
                station_routes[(station, line_of_route.get(route))].add(route)

    # A line recorded with old labels may no longer serve the station (Hashtgerd and Mamut left line 5 for the
    # Hashtgerd line, Nov 2026): such a platform line says nothing.
    lines_at: dict[int, set] = defaultdict(set)
    for sid, line in conn.execute("SELECT rs.station_id, r.line_id FROM route_stop rs JOIN route r ON r.id = rs.route_id"):
        lines_at[sid].add(line)

    def platform_line(station: int, acc: Acc) -> str | None:
        return acc.platform_line if acc.platform_line in lines_at[station] else None

    def direction(station: int, acc: Acc) -> str | None:
        route = acc.platform_route
        if not route or line_of_route.get(route) not in lines_at[station]:
            return None
        return route if len(station_routes[(station, line_of_route.get(route))]) >= 2 else None

    now = int(time.time() * 1000)
    stats = PromoteStats()
    cell_rows, neighbor_rows = [], []
    verdict: dict[tuple, dict[int, str]] = {}
    for key, per_station in serving.items():
        decided = decide(per_station, graph, cfg)
        verdict[key] = {s: st for s, (st, _) in decided.items()}
        for station, (status, share) in decided.items():
            a = per_station[station]
            cell_rows.append((*key, station, status, round(a.weight, 3), round(share, 4), a.samples,
                              len(a.devices), len(a.days), a.rsrp_avg, platform_line(station, a),
                              direction(station, a),
                              a.extra.get("area_code"),
                              a.extra.get("pci"), a.extra.get("arfcn"), now))
            stats.cells[status] += 1
    for key, per_station in neighbor.items():
        for station, (status, share) in decide(per_station, graph, cfg, cfg.neighbor_min_samples).items():
            a = per_station[station]
            neighbor_rows.append((*key, station, status, round(a.weight, 3), round(share, 4), a.samples,
                                  len(a.devices), len(a.days), a.rsrp_avg, now))
            stats.neighbors[status] += 1

    with transaction(conn):
        conn.execute("DELETE FROM cell_station")
        conn.execute("DELETE FROM neighbor_station")
        conn.executemany("INSERT INTO cell_station (mcc, mnc, rat, cid, station_id, status, weight, share, samples, "
                         "devices, days, rsrp_avg, line_id, route_id, area_code, pci, arfcn, updated_at) "
                         "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", cell_rows)
        conn.executemany("INSERT INTO neighbor_station (mcc, mnc, rat, arfcn, pci, station_id, status, weight, share, "
                         "samples, devices, days, rsrp_avg, updated_at) "
                         "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", neighbor_rows)

        # Device reputation: agreement with the final verified mappings.
        for dev, pairs in claims.items():
            role, _ = devices.get(dev, ("user", 0.5))
            if role != "user":
                continue
            agreed = disagreed = 0
            for key, station in pairs:
                statuses = verdict[key]
                if statuses.get(station) == "verified":
                    agreed += 1
                elif "verified" in statuses.values():
                    disagreed += 1
            trust = max(0.05, min(1.0, (1 + agreed) / (2 + agreed + 3 * disagreed)))
            conn.execute("UPDATE device SET trust = ?, agreed = ?, disagreed = ? WHERE hash = ?",
                         (round(trust, 3), agreed, disagreed, dev))
            stats.devices_updated += 1
    return stats
