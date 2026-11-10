"""Offline experiment: six ways to identify the metro station better, tested on recorded rides.

Leave-one-session-out: every ride with enough labelled scans is held out in turn; the
knowledge (cell -> station, RSRP fingerprints ...) is learned from the OTHER rides only.

  python -I tools/exp_signal.py   -> writes <out>/results.json (see docs build script)
"""

import json
import math
import random
import sqlite3
import sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np

DB = Path(__file__).resolve().parents[1] / "data" / "metro_master.db"
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
M_SMOOTH = 6.0         # pseudo-samples that pull a station's cell frequency to the background
KNOWN_MIN = 5          # a station must have this many training labels to be a candidate
WINDOW = 10            # scans (30 s) for the "signal curve" method
MIN_LABELS = 40        # a session needs this many labelled scans to be a test fold


# ---------------------------------------------------------------- data
def load():
    c = sqlite3.connect(f"file:{DB}?mode=ro", uri=True)
    st = {r[0]: dict(name=r[1], lat=r[2], lon=r[3]) for r in c.execute("select id,name_fa,lat,lon from station")}
    # metro stations and their neighbours along each route
    adj = defaultdict(set)
    metro = set()
    lines_of = defaultdict(set)
    for (rid,) in c.execute("select id from route where id like 'tehran-%' "):
        line = rid.split(":")[0]
        seq = [r[0] for r in c.execute("select station_id from route_stop where route_id=? order by seq", (rid,))]
        for a, b in zip(seq, seq[1:]):
            adj[a].add(b)
            adj[b].add(a)
        metro.update(seq)
        for s in seq:
            lines_of[s].add(line)
    sessions = {}
    for sid, mode in c.execute("select id,mode from session"):
        sessions[sid] = dict(mode=mode, scans=[])
    scan_by_id = {}
    for r in c.execute("select id,session_id,t,gps_lat,gps_lon,gps_acc,gps_age_ms,est_station_id from scan order by session_id,t"):
        s = dict(id=r[0], t=r[2], gps=(r[3], r[4], r[5], r[6]) if r[3] is not None else None, est=r[7], cells=[], label=None)
        sessions[r[1]]["scans"].append(s)
        scan_by_id[r[0]] = s
    for r in c.execute("select scan_id,slot,mnc,rat,registered,cid,pci,arfcn,rsrp from scan_cell"):
        s = scan_by_id.get(r[0])
        if s is not None and r[2] != "000":
            s["cells"].append(dict(slot=r[1], mnc=r[2], rat=r[3], reg=bool(r[4]), cid=r[5], pci=r[6], arfcn=r[7], rsrp=r[8]))
    for r in c.execute("select scan_id,station_id,method from label"):
        s = scan_by_id.get(r[0])
        if s is not None:
            s["label"] = r[1]
            s["method"] = r[2]
    return st, adj, metro, lines_of, sessions


def key_of(cell):
    if cell["cid"] is not None:
        return ("S", cell["mnc"], cell["rat"], cell["cid"])
    if cell["arfcn"] is not None and cell["pci"] is not None:
        return ("N", cell["mnc"], cell["rat"], cell["arfcn"], cell["pci"])
    return None


def scan_obs(scan):
    """key -> best rsrp in this scan (serving key also remembered per slot for handovers)."""
    obs = {}
    for cell in scan["cells"]:
        k = key_of(cell)
        if k is None:
            continue
        r = cell["rsrp"]
        if k not in obs or (r is not None and (obs[k] is None or r > obs[k])):
            obs[k] = r
    return obs


def serving_keys(scan):
    return {c["slot"]: key_of(c) for c in scan["cells"] if c["reg"] and key_of(c)}


# ---------------------------------------------------------------- features per scan
def make_features(scans, window):
    """Per scan: dict key -> (peak rsrp in window, now - peak) plus handover keys."""
    obs = [scan_obs(s) for s in scans]
    serv = [serving_keys(s) for s in scans]
    feats = []
    last_cell = {}        # slot -> (key, since index)
    prev_cell = {}        # slot -> previous distinct key
    prev_t = {}
    for i, s in enumerate(scans):
        # handover context: previous distinct serving key per slot (forgotten after 120 s of silence)
        ho = set()
        for slot, k in serv[i].items():
            cur = last_cell.get(slot)
            if cur is None or cur[0] != k or s["t"] - prev_t.get(slot, s["t"]) > 120000:
                if cur is not None and s["t"] - prev_t.get(slot, s["t"]) <= 120000 and cur[0] != k:
                    prev_cell[slot] = cur[0]
                elif cur is not None and s["t"] - prev_t.get(slot, s["t"]) > 120000:
                    prev_cell.pop(slot, None)
                last_cell[slot] = (k, i)
            prev_t[slot] = s["t"]
            if slot in prev_cell and last_cell[slot][0] == k:
                ho.add(("H", prev_cell[slot], k))
        lo = max(0, i - window + 1)
        peak = {}
        for j in range(lo, i + 1):
            if scans[i]["t"] - scans[j]["t"] > window * 3500:
                continue
            for k, r in obs[j].items():
                if k not in peak or peak[k] is None or (r is not None and r > peak[k]):
                    peak[k] = r
        f = {}
        for k, pk in peak.items():
            now = obs[i].get(k)
            f[k] = (pk, (now - pk) if (now is not None and pk is not None) else None, k in obs[i])
        for h in ho:
            f[h] = (None, None, True)
        feats.append(f)
    return feats


# ---------------------------------------------------------------- models
class Naive:
    """Presence (+ optional signal level) naive Bayes over cells, per station."""

    def __init__(self, examples, stations, use_rsrp, use_ho, use_nb, tau=0.34, a=0.3, ghost=20):
        # examples: list of (features, station)
        self.use_rsrp, self.use_ho, self.use_nb, self.tau = use_rsrp, use_ho, use_nb, tau
        self.sidx = {s: i for i, s in enumerate(stations)}
        S = len(stations)
        self.S = S
        N = np.zeros(S)
        cnt = defaultdict(lambda: np.zeros(S))
        vals = defaultdict(lambda: defaultdict(list))
        allv = defaultdict(list)
        for f, s in examples:
            if s not in self.sidx:
                continue
            i = self.sidx[s]
            N[i] += 1
            for k, (pk, dl, _now) in f.items():
                if not self._ok(k):
                    continue
                cnt[k][i] += 1
                if pk is not None:
                    vals[k][i].append(pk)
                    allv[k].append(pk)
        tot = max(N.sum(), 1.0)
        self.N = N
        self.pres = {}
        self.gauss = {}
        for k, v in cnt.items():
            qbg = (v.sum() + a) / (tot + 2 * a)
            q = (v + M_SMOOTH * qbg) / (N + M_SMOOTH)      # m-estimate: few samples -> stay near the background
            self.pres[k] = np.log(q / qbg)
            if use_rsrp and k[0] == "S" or (use_rsrp and use_nb and k[0] == "N"):
                bgm = np.mean(allv[k]) if allv[k] else -95.0
                bgs = max(np.std(allv[k]), 4.0) if len(allv[k]) > 2 else 8.0
                g = {}
                for i, arr in vals[k].items():
                    if len(arr) >= 3:
                        g[i] = (float(np.mean(arr)), max(float(np.std(arr)), 3.0))
                self.gauss[k] = (g, bgm, bgs)

    def _ok(self, k):
        if k[0] == "H":
            return self.use_ho
        if k[0] == "N":
            return self.use_nb
        return True

    @staticmethod
    def _lognorm(x, m, s):
        return -0.5 * ((x - m) / s) ** 2 - math.log(s)

    def scores(self, f):
        sc = np.zeros(self.S)
        n_ev = 0
        for k, (pk, dl, now) in f.items():
            if k not in self.pres:
                continue
            if k[0] != "H" and not now and k not in self.gauss:
                pass
            n_ev += 1
            v = self.pres[k].copy()
            if self.use_rsrp and k in self.gauss and pk is not None:
                g, bm, bs = self.gauss[k]
                bgl = self._lognorm(pk, bm, bs)
                for i, (m, s) in g.items():
                    v[i] += max(min(self._lognorm(pk, m, s) - bgl, 5.0), -6.0)
            sc += np.clip(v, -8.0, 6.0)
        return sc * self.tau, n_ev


class AppLike:
    """What the phone does today: verified serving cells (x p x signal), weak neighbours, no history."""

    def __init__(self, examples, stations, minsamp=3, serving_w=3.0, neighbor_w=0.8):
        self.sidx = {s: i for i, s in enumerate(stations)}
        self.S = len(stations)
        cnt = defaultdict(Counter)
        for f, s in examples:
            if s not in self.sidx:
                continue
            for k in f:
                if k[0] in "SN":
                    cnt[k][s] += 1
        self.k = {}
        for k, c in cnt.items():
            tot = sum(c.values())
            if tot >= (minsamp if k[0] == "S" else 2):
                self.k[k] = [(self.sidx[s], n / tot) for s, n in c.items()]
        self.sw, self.nw = serving_w, neighbor_w

    def scores(self, f, rsrp_now):
        sc = np.zeros(self.S)
        n = 0
        for k, _ in f.items():
            if k not in self.k or k[0] == "H":
                continue
            n += 1
            for i, p in self.k[k]:
                if k[0] == "S":
                    r = rsrp_now.get(k)
                    sig = 1.0 if r is None else min(max((r + 115) / 30.0, 0.25), 1.0)
                    sc[i] += self.sw * p * sig
                else:
                    sc[i] += self.nw * p
        return sc, n


def gps_scores(scan, st, stations, radius=150.0):
    g = scan["gps"]
    sc = np.zeros(len(stations))
    if not g or g[2] is None or g[2] > 60 or (g[3] is not None and g[3] > 10000):
        return sc, False
    lat, lon, acc = g[0], g[1], g[2]
    best = []
    for i, s in enumerate(stations):
        sl, so = st[s]["lat"], st[s]["lon"]
        if sl is None:
            continue
        d = math.hypot((sl - lat) * 111000, (so - lon) * 111000 * math.cos(math.radians(lat)))
        best.append((d, i))
    best.sort()
    for d, i in best[:4]:
        lim = max(radius, 2.5 * acc)
        if d <= lim:
            sc[i] += 4.0 * (1 - d / lim) ** 0.7
    return sc, True


# ---------------------------------------------------------------- HMM
def hmm_run(scans, emis, stations, adj, p_stay=0.96, p_jump=0.002):
    S = len(stations)
    sidx = {s: i for i, s in enumerate(stations)}
    nb = [[sidx[x] for x in adj.get(s, ()) if x in sidx] for s in stations]
    belief = np.full(S, 1.0 / S)
    out = []
    prev_t = None
    for scan, e in zip(scans, emis):
        if prev_t is not None:
            gap = (scan["t"] - prev_t) / 1000.0
            steps = max(1, min(int(round(gap / 3.0)), 20))
            if gap > 120:
                belief = 0.5 * belief + 0.5 / S
                steps = 1
            for _ in range(steps):
                nxt = np.zeros(S)
                for i in range(S):
                    b = belief[i]
                    if b < 1e-12:
                        continue
                    nxt[i] += b * p_stay
                    k = len(nb[i])
                    mv = (1 - p_stay - p_jump)
                    if k:
                        for j in nb[i]:
                            nxt[j] += b * mv / k
                    else:
                        nxt[i] += b * mv
                nxt += belief.sum() * p_jump / S
                belief = nxt / nxt.sum()
        prev_t = scan["t"]
        belief = belief * np.exp(e - e.max())
        belief /= belief.sum()
        out.append(belief.copy())
    return out


def contract(adj, known):
    out = {}
    for s0 in known:
        found, seen, st = set(), {s0}, [s0]
        while st:
            x = st.pop()
            for y in adj.get(x, ()):
                if y in seen:
                    continue
                seen.add(y)
                if y in known:
                    found.add(y)
                else:
                    st.append(y)
        out[s0] = found
    return out


# ---------------------------------------------------------------- evaluation
def hops(a, b, adj):
    if a == b:
        return 0
    seen = {a}
    fr = [a]
    d = 0
    while fr and d < 30:
        d += 1
        nx = []
        for x in fr:
            for y in adj.get(x, ()):
                if y == b:
                    return d
                if y not in seen:
                    seen.add(y)
                    nx.append(y)
        fr = nx
    return 99


def stops_of(scans):
    """Runs of consecutive labelled scans with the same station."""
    runs, cur = [], []
    for i, s in enumerate(scans):
        if s["label"] is None:
            if cur:
                runs.append(cur)
            cur = []
            continue
        if cur and (scans[cur[-1]]["label"] != s["label"] or s["t"] - scans[cur[-1]]["t"] > 25000):
            runs.append(cur)
            cur = []
        cur.append(i)
    if cur:
        runs.append(cur)
    return [r for r in runs if len(r) >= 3]



def main():
    st, adj, metro, lines_of, sessions = load()
    stations = sorted(metro)
    sidx = {s: i for i, s in enumerate(stations)}
    labelled = {sid: [s for s in d["scans"] if s["label"] in sidx] for sid, d in sessions.items()}
    folds = [sid for sid in sessions if len(labelled[sid]) >= MIN_LABELS]
    folds.sort(key=lambda x: sessions[x]["scans"][0]["t"])
    # test set of a fold = scans at stations the OTHER rides have seen (any method can only know those)
    counts = {sid: Counter(s["label"] for s in labelled[sid]) for sid in sessions}
    evalset = {}
    for f in folds:
        other = Counter()
        for sid in sessions:
            if sid != f:
                other.update(counts[sid])
        evalset[f] = {s for s, n in other.items() if n >= KNOWN_MIN}
    n_eval = {f: sum(1 for s in labelled[f] if s["label"] in evalset[f]) for f in folds}
    folds = [f for f in folds if n_eval[f] >= 30]
    print("folds", len(folds), [n_eval[f] for f in folds])

    feats1 = {sid: make_features(d["scans"], 1) for sid, d in sessions.items() if any(s["label"] for s in d["scans"])}
    featsW = {sid: make_features(sessions[sid]["scans"], WINDOW) for sid in feats1}

    def train_examples(feats, exclude, only=None, edge_cut=0, methods=("survey", "confirm", "sandwich")):
        ex = []
        for sid in feats:
            if sid == exclude or (only is not None and sid not in only):
                continue
            scans = sessions[sid]["scans"]
            skip = set()
            if edge_cut:
                for r in stops_of(scans):
                    skip.update(r[:edge_cut])
                    skip.update(r[-edge_cut:])
            for i, s in enumerate(scans):
                if s["label"] in sidx and s.get("method") in methods and i not in skip:
                    ex.append((feats[sid][i], s["label"]))
        return ex

    def run(method, fold, only=None, edge_cut=0, methods=("survey", "confirm", "sandwich")):
        scans = sessions[fold]["scans"]
        F1, FW = feats1[fold], featsW[fold]
        rs = [scan_obs(s) for s in scans]
        n = len(scans)
        em = [np.zeros(len(stations)) for _ in range(n)]
        ex1 = train_examples(feats1, fold, only, edge_cut, methods)
        exW = train_examples(featsW, fold, only, edge_cut, methods)
        known = sorted(s for s, c in Counter(s for _, s in ex1).items() if c >= KNOWN_MIN)
        kidx = [sidx[s] for s in known]
        parts = method["parts"]
        if "app" in parts:
            m = AppLike(ex1, stations)
            for i in range(n):
                em[i] = em[i] + m.scores(F1[i], rs[i])[0]
        if "nb" in parts or "nbr" in parts or "nbw" in parts:
            win = "nbw" in parts
            m = Naive(exW if win else ex1, stations, use_rsrp="nb" not in parts, use_ho=method.get("ho", False), use_nb=method.get("nbkeys", False), tau=method.get("tau", 2.0))
            for i in range(n):
                em[i] = em[i] + m.scores((FW if win else F1)[i])[0]
        if "gps" in parts:
            for i in range(n):
                em[i] = em[i] + gps_scores(scans[i], st, stations)[0]
        em = [e[kidx] for e in em]
        if method.get("hmm"):
            post = hmm_run(scans, em, known, contract(adj, set(known)))
        else:
            post = []
            for e in em:
                if e.max() - e.min() < 1e-9:
                    post.append(None)
                else:
                    p = np.exp(e - e.max())
                    post.append(p / p.sum())
        return post, scans, known

    def evaluate(method, truth=None, **kw):
        tot = n_ok = n_none = stop_ok = stop_tot = early_ok = early_tot = 0
        hop_hist, conf, lat = Counter(), Counter(), []
        per_fold = {}
        for f in folds:
            post, scans, known = run(method, f, **kw)
            lab = (lambda s: truth[f][s["id"]]) if truth else (lambda s: s["label"])
            ok = tt = 0

            def pred_of(i):
                return None if post[i] is None else known[int(np.argmax(post[i]))]

            for i, s in enumerate(scans):
                L = lab(s)
                if L not in evalset[f]:
                    continue
                tt += 1
                pred = pred_of(i)
                if pred is None:
                    n_none += 1
                    hop_hist["none"] += 1
                elif pred == L:
                    ok += 1
                    hop_hist["0"] += 1
                else:
                    h = hops(pred, L, adj)
                    hop_hist[str(min(h, 5)) if h < 99 else "far"] += 1
                    conf[(L, pred)] += 1
            tot += tt
            n_ok += ok
            per_fold[f[:8]] = (ok, tt)
            for r in stops_of(scans):
                if lab(scans[r[0]]) not in evalset[f]:
                    continue
                stop_tot += 1
                mid = r[len(r) // 2]
                stop_ok += pred_of(mid) == lab(scans[mid])
                for x in r[:8]:
                    early_tot += 1
                    early_ok += pred_of(x) == lab(scans[x])
                d = None
                for j in range(len(r)):
                    if all(pred_of(x) == lab(scans[x]) for x in r[j:]):
                        d = (scans[r[j]]["t"] - scans[r[0]]["t"]) / 1000.0
                        break
                lat.append(d)
        got = [x for x in lat if x is not None]
        return dict(
            acc=n_ok / tot, n=tot, ok=n_ok, none=n_none, stop_acc=stop_ok / stop_tot, stops=stop_tot,
            settled=len(got) / len(lat), delay_med=float(np.median(got)) if got else None,
            delay_p90=float(np.percentile(got, 90)) if got else None, early_acc=early_ok / max(early_tot, 1),
            hops=dict(hop_hist), per_fold=per_fold, conf=[(a, b, n) for (a, b), n in conf.most_common(8)],
        )

    M = {
        "A0": ("اپ امروز: هر اسکن جدا", dict(parts=["app"])),
        "A1": ("اپ امروز + HMM", dict(parts=["app"], hmm=True)),
        "B0": ("اثر انگشت: فقط حضور آنتن", dict(parts=["nb"])),
        "B1": ("اثر انگشت + قدرت سیگنال", dict(parts=["nbr"])),
        "B2": ("اثر انگشت + قدرت + HMM", dict(parts=["nbr"], hmm=True)),
        "C0": ("منحنی ۳۰ ثانیه", dict(parts=["nbw"])),
        "C1": ("منحنی ۳۰ ثانیه + HMM", dict(parts=["nbw"], hmm=True)),
        "D0": ("اثر انگشت + ترتیب تغییر آنتن", dict(parts=["nbr"], ho=True)),
        "D1": ("اثر انگشت + ترتیب تغییر آنتن + HMM", dict(parts=["nbr"], ho=True, hmm=True)),
        "E1": ("اپ + GPS + HMM", dict(parts=["app", "gps"], hmm=True)),
        "F1": ("ترکیب بدون GPS", dict(parts=["nbw"], ho=True, hmm=True)),
        "F0": ("ترکیب کامل با GPS", dict(parts=["nbw", "gps"], ho=True, hmm=True)),
    }
    if len(sys.argv) > 2 and sys.argv[2] == "tune":
        for tau in (0.34, 1.0, 2.0, 4.0):
            for nbk in (False, True):
                for name, parts in (("nbr", ["nbr"]), ("nb", ["nb"])):
                    r = evaluate(dict(parts=parts, tau=tau, nbkeys=nbk))
                    r2 = evaluate(dict(parts=parts, tau=tau, nbkeys=nbk, hmm=True))
                    print(name, "tau", tau, "neighbors", nbk, "scan", round(r["acc"], 3), "hmm", round(r2["acc"], 3))
        for per_fold in [evaluate(dict(parts=["app"]))["per_fold"], evaluate(dict(parts=["nbr"], tau=2.0, nbkeys=False, hmm=True))["per_fold"]]:
            print(per_fold)
        return
    res = {"methods": {}}
    for code, (name, m) in M.items():
        r = evaluate(m)
        r["name"] = name
        res["methods"][code] = r
        print(f"{code} {name:40s} acc={r['acc']:.3f} stop={r['stop_acc']:.3f} early={r['early_acc']:.3f} none={r['none']} settle={r['settled']:.2f} p90={r['delay_p90']}")

    # recorded estimate of the phone (leaky: its knowledge had these rides in it) - reference only
    rec_ok = rec_tot = 0
    for f in folds:
        for s in sessions[f]["scans"]:
            if s["label"] in evalset[f]:
                rec_tot += 1
                rec_ok += s["est"] == s["label"]
    res["recorded"] = dict(acc=rec_ok / rec_tot, n=rec_tot)

    # GPS on its own
    ring = defaultdict(lambda: [0, 0])
    g_n = 0
    dists = []
    for f in folds:
        for s in sessions[f]["scans"]:
            g = s["gps"]
            if s["label"] not in evalset[f] or not g or g[2] is None or g[2] > 100:
                continue
            g_n += 1
            lat0, lon0 = g[0], g[1]
            ds = sorted((math.hypot((st[x]["lat"] - lat0) * 111000, (st[x]["lon"] - lon0) * 111000 * 0.81), x) for x in stations if st[x]["lat"])
            near_d, near = ds[0]
            true_d = next(d for d, x in ds if x == s["label"])
            dists.append(true_d)
            for R in (100, 200, 400, 800):
                if near_d <= R:
                    ring[R][0] += 1
                    ring[R][1] += near == s["label"]
    res["gps"] = dict(fixes=g_n, labelled=sum(n_eval.values()), rings={str(k): v for k, v in ring.items()},
                      true_d_q=[float(np.percentile(dists, q)) for q in (10, 25, 50, 75, 90)] if dists else None)
    print("gps", res["gps"])

    best = dict(parts=["nbw"], ho=True, hmm=True)
    curve = {}
    for code, meth in (("A0", M["A0"][1]), ("B2", M["B2"][1]), ("F1", best)):
        curve[code] = {}
        for k in (1, 2, 3, 4, 5, 6):
            rng = random.Random(7)
            accs = []
            for rep in range(4):
                tot = ok = 0
                for f in folds:
                    others = [x for x in sessions if x != f and labelled[x]]
                    only = set(rng.sample(others, min(k, len(others))))
                    post, scans, known = run(meth, f, only=only)
                    for i, s in enumerate(scans):
                        if s["label"] in evalset[f]:
                            tot += 1
                            ok += post[i] is not None and s["label"] in known and known[int(np.argmax(post[i]))] == s["label"]
                accs.append(ok / tot)
            curve[code][k] = (float(np.mean(accs)), float(np.min(accs)), float(np.max(accs)))
            print("learn", code, k, curve[code][k])
    res["curve"] = curve
    hyg = {}
    for label, kw in {
        "همهٔ برچسب‌ها": dict(),
        "فقط ثبت دستی (survey)": dict(methods=("survey",)),
        "حذف ۲ اسکن اول و آخر هر توقف": dict(edge_cut=2),
        "حذف ۴ اسکن اول و آخر هر توقف": dict(edge_cut=4),
    }.items():
        hyg[label] = evaluate(best, **kw)["acc"]
        print("hyg", label, hyg[label])
    res["hygiene"] = hyg

    # bad taps: flip a share of the TRAINING labels to a random station; test truth stays the real one
    truth = {f: {s["id"]: s["label"] for s in sessions[f]["scans"]} for f in folds}
    orig = {sid: [s["label"] for s in sessions[sid]["scans"]] for sid in feats1}
    noise = {}
    for share in (0.0, 0.05, 0.10, 0.20, 0.30):
        for sid in feats1:
            for s, l in zip(sessions[sid]["scans"], orig[sid]):
                s["label"] = l
        if share:
            pool = [s for sid in feats1 for s in sessions[sid]["scans"] if s["label"] in sidx]
            wr = random.Random(3)
            for s in wr.sample(pool, int(len(pool) * share)):
                s["label"] = wr.choice(stations)
        row = {}
        for code in ("A0", "B2", "F1"):
            row[code] = evaluate(M[code][1], truth=truth)["acc"]
        noise[str(share)] = row
        print("noise", share, row)
    for sid in feats1:
        for s, l in zip(sessions[sid]["scans"], orig[sid]):
            s["label"] = l
    res["noise"] = noise
    res["meta"] = dict(folds=len(folds), stations=len(stations), eval_scans=sum(n_eval.values()),
                       labelled_total=sum(len(v) for v in labelled.values()))
    res["illus"] = illustrate(sessions, folds, sidx, st)
    # one ride shown scan by scan: truth against three methods
    show = max((f for f in folds if n_eval[f] >= 200), key=lambda f: n_eval[f] - res["methods"]["A0"]["per_fold"][f[:8]][0])
    tl = {}
    for code in ("A0", "D1", "F1"):
        post, scans, known = run(M[code][1], show)
        tl[code] = [None if p is None else known[int(np.argmax(p))] for p in post]
    scans = sessions[show]["scans"]
    res["timeline"] = dict(session=show[:8], t=[s["t"] for s in scans], truth=[s["label"] if s["label"] in evalset[show] else None for s in scans], pred=tl)
    # cells heard at several stations: the signal levels that separate (or not) two stations
    by_key = defaultdict(lambda: defaultdict(list))
    for sid in sessions:
        for s in sessions[sid]["scans"]:
            if s["label"] in sidx:
                for c in s["cells"]:
                    if c["reg"] and c["cid"] is not None and c["rsrp"] is not None:
                        by_key[key_of(c)][s["label"]].append(c["rsrp"])
    shared = []
    for k, d in by_key.items():
        good = {x: v for x, v in d.items() if len(v) >= 12}
        if len(good) >= 2:
            shared.append((sum(len(v) for v in good.values()), k, good))
    shared.sort(key=lambda x: -x[0])
    res["shared_cells"] = [dict(key=list(k), stations={str(x): v for x, v in g.items()}) for _, k, g in shared[:4]]
    names = {}
    for sid in set(x for x in range(0)) | set():
        pass
    used = set(res["timeline"]["truth"]) | {x for c in tl.values() for x in c} | {int(x) for sc in res["shared_cells"] for x in sc["stations"]}
    used.discard(None)
    res["names"] = {str(x): st[x]["name"] for x in used}
    res["names_all"] = {str(x): st[x]["name"] for x in stations}
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "results.json").write_text(json.dumps(res, ensure_ascii=False, indent=1, default=str), encoding="utf-8")
    print("saved")


def illustrate(sessions, folds, sidx, st):
    il = {}
    best = max(folds, key=lambda f: sum(1 for s in sessions[f]["scans"] if s["label"]))
    il["session"] = best
    il["series"] = [dict(t=s["t"], label=s["label"], reg=[(c["slot"], list(key_of(c)), c["rsrp"]) for c in s["cells"] if c["reg"] and key_of(c) and c["rsrp"] is not None]) for s in sessions[best]["scans"]]
    return il


if __name__ == "__main__":
    main()
