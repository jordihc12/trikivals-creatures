"""Analyse a client benchmark session written by tvc-bench + run-client-bench.ps1.

Usage: python3 analyze_client.py <session dir> [<session dir> ...]   (results/client/<yyyyMMdd-HHmm>)
Writes <first session dir>/analysis.md and analysis-runs.csv, prints the report.

Per run (one scenario of one launch): average FPS (frames / time), median frame time, 99th and 99.9th
percentile frame time, 1% and 0.1% lows (average FPS over the slowest 1% / 0.1% of frames), frames over
33.3 / 50 ms, client tick ms per frame, integrated-server tick ms, entities seen.
Per build and scenario: median over repetitions + spread (min..max). Then post vs pre, our creatures vs
their vanilla counterparts, riding, the half-size check (CPU or GPU bound) and the JFR files.
"""
import csv
import glob
import math
import os
import statistics
import sys

VANILLA_PAIR = {"pejelagarto300": "axolotl300", "jungle_prey": "axolotl_prey", "albino_prey": "axolotl_prey",
                "dracopez300": "cod300", "palgaster300": "horse300", "ride_palgaster": "ride_horse"}
HUNTS = ("jungle_prey", "albino_prey", "axolotl_prey")


def read_csv_with_header(path):
    header, rows = {}, []
    with open(path, newline="", encoding="utf-8") as f:
        lines = f.read().splitlines()
    body = []
    for ln in lines:
        if ln.startswith("# "):
            k, _, v = ln[2:].partition("=")
            header[k] = v
        else:
            body.append(ln)
    for r in csv.DictReader(body):
        rows.append(r)
    return header, rows


def fnum(x):
    try:
        return float(x)
    except (TypeError, ValueError):
        return math.nan


def pct(sorted_vals, q):
    if not sorted_vals:
        return math.nan
    i = min(len(sorted_vals) - 1, max(0, math.ceil(q * len(sorted_vals)) - 1))
    return sorted_vals[i]


def low_fps(sorted_vals, frac):
    if not sorted_vals:
        return math.nan
    k = max(1, round(len(sorted_vals) * frac))
    worst = sorted_vals[-k:]
    return k * 1000.0 / sum(worst)


def analyse_run(frames_path):
    h, rows = read_csv_with_header(frames_path)
    ft = [fnum(r["frame_ms"]) for r in rows]
    tick = [fnum(r["client_tick_ms"]) for r in rows]
    s = sorted(ft)
    total = sum(ft)
    res = {
        "file": os.path.relpath(frames_path),
        "build": h.get("build", "?"), "rep": h.get("rep", "?"), "kind": h.get("kind", "main"),
        "scenario": h.get("scenario", "?"), "frames": len(ft),
        "avg_fps": len(ft) * 1000.0 / total if total else math.nan,
        "median_ms": statistics.median(ft) if ft else math.nan,
        "p99_ms": pct(s, 0.99), "p999_ms": pct(s, 0.999),
        "low1_fps": low_fps(s, 0.01), "low01_fps": low_fps(s, 0.001),
        "max_ms": s[-1] if s else math.nan,
        "over33": sum(1 for v in ft if v > 33.4), "over50": sum(1 for v in ft if v > 50),
        "client_tick_ms_per_frame": statistics.fmean(tick) if tick else math.nan,
        "gpu": h.get("gpu_renderer", "?"), "framebuffer": h.get("framebuffer", "?"),
        "window_requested": h.get("window_requested", ""), "expected": fnum(h.get("expected_entities")),
        "jar_sha256": h.get("jar_sha256", "")[:12], "time": h.get("time", ""),
    }
    sec_path = frames_path.replace("-frames.csv", "-seconds.csv")
    if os.path.exists(sec_path):
        _, srows = read_csv_with_header(sec_path)
        srows = [r for r in srows if fnum(r["frames"]) > 0]  # older files had a trailing 0-frame row
        st = [fnum(r["server_tick_avg_ms"]) for r in srows if r["server_tick_avg_ms"]]
        stmax = [fnum(r["server_tick_max_ms"]) for r in srows if r["server_tick_max_ms"]]
        ent = [fnum(r["target_entities"]) for r in srows]
        rend = [fnum(r["rendered_entities"]) for r in srows if fnum(r["rendered_entities"]) >= 0]
        speed = [fnum(r["mount_speed_bps"]) for r in srows if r["mount_speed_bps"]]
        res.update({
            "server_tick_ms": statistics.fmean(st) if st else math.nan,
            "server_tick_max_ms": max(stmax) if stmax else math.nan,
            "entities": statistics.fmean(ent) if ent else math.nan,
            "rendered": statistics.fmean(rend) if rend else math.nan,
            "paused_s": sum(1 for r in srows if r["paused"] == "true"),
            "ride_speed_bps": statistics.fmean(speed) if speed else math.nan,
            "riding_s": sum(1 for r in srows if r["riding"] == "true"),
            "seconds": len(srows),
        })
        if srows and "prey_hurt" in srows[0]:
            ph = [fnum(r["prey_hurt"]) for r in srows if fnum(r["prey_hurt"]) >= 0]
            pr = [fnum(r["projectiles"]) for r in srows if fnum(r["projectiles"]) >= 0]
            res["prey_hurt_end"] = ph[-1] if ph else math.nan
            res["projectiles_mean"] = statistics.fmean(pr) if pr else math.nan
    return res


def flags(r):
    out = []
    if "NVIDIA" not in r["gpu"]:
        out.append("not on the NVIDIA GPU")
    if r.get("window_requested") and r["framebuffer"] != r["window_requested"] and r["kind"] != "fullscreen":
        out.append(f"window {r['framebuffer']} (asked {r['window_requested']})")
    if r.get("paused_s", 0):
        out.append(f"paused {r['paused_s']} s")
    if not math.isnan(r["expected"]) and r["expected"] > 0 and r.get("entities", 0) < 0.95 * r["expected"]:
        out.append(f"only {r.get('entities', 0):.0f}/{r['expected']:.0f} entities")
    rend = r.get("rendered", math.nan)
    if not math.isnan(r["expected"]) and r["expected"] > 0 and not math.isnan(rend) and rend > 0 and rend < 0.9 * r["expected"]:
        out.append(f"only {rend:.0f}/{r['expected']:.0f} drawn per frame")
    if not math.isnan(r["expected"]) and r["expected"] > 0 and not (rend > 0):
        out.append("drawn-entity count missing (old tvc-bench jar): can't confirm the creatures were drawn")
    if r["scenario"].startswith("ride_") and r.get("riding_s", 0) < r.get("seconds", 0) - 1:
        out.append("not riding the whole time")
    if r["scenario"].startswith("ride_") and not (r.get("ride_speed_bps", 0) > 2):
        out.append(f"mount barely moved ({r.get('ride_speed_bps', math.nan):.1f} b/s)")
    if r["scenario"] in HUNTS and not (r.get("prey_hurt_end", 0) > 0):
        out.append("no prey hurt: the hunt didn't happen (or the old jar without the prey counter)")
    if r["scenario"] == "albino_prey" and not (r.get("projectiles_mean", 0) > 0):
        out.append("no spit projectiles seen")
    if abs(r["median_ms"] - 33.3) < 0.7:
        out.append("median frame ~33 ms: FPS capped (inactivity limit / vsync?)")
    return out


def med(vals):
    vals = [v for v in vals if not math.isnan(v)]
    return statistics.median(vals) if vals else math.nan


def fmt(v, d=1):
    return "-" if v is None or (isinstance(v, float) and math.isnan(v)) else f"{v:.{d}f}"


def pchg(new, old):
    if any(math.isnan(x) for x in (new, old)) or old == 0:
        return "-"
    return f"{(new / old - 1) * 100:+.1f}%"


def main(dirs):
    files = []
    for d in dirs:
        files += glob.glob(os.path.join(d, "**", "*-frames.csv"), recursive=True)
    if not files:
        print("no *-frames.csv found")
        return
    runs = [analyse_run(f) for f in sorted(files)]
    out_dir = dirs[0]

    cols = list(runs[0].keys())
    for r in runs:
        for k in r:
            if k not in cols:
                cols.append(k)
    with open(os.path.join(out_dir, "analysis-runs.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=cols)
        w.writeheader()
        for r in runs:
            w.writerow({k: (f"{v:.3f}" if isinstance(v, float) else v) for k, v in r.items()})

    L = []
    L.append(f"# Client benchmark analysis ({', '.join(os.path.basename(os.path.normpath(d)) for d in dirs)})\n")
    first = runs[0]
    L.append(f"GPU: {first['gpu']}; framebuffer {first['framebuffer']}; {len(runs)} runs.\n")

    bad = [(r, flags(r)) for r in runs]
    bad = [(r, fl) for r, fl in bad if fl]
    if bad:
        L.append("## Warnings\n")
        for r, fl in bad:
            L.append(f"- {r['build']} r{r['rep']} {r['scenario']}: " + "; ".join(fl))
        L.append("")

    main_runs = [r for r in runs if r["kind"] == "main"]
    groups = {}
    for r in main_runs:
        groups.setdefault((r["scenario"], r["build"]), []).append(r)
    scenarios = []
    for r in main_runs:
        if r["scenario"] not in scenarios:
            scenarios.append(r["scenario"])
    builds = sorted({r["build"] for r in main_runs}, key=lambda b: {"pre": 0, "post": 1}.get(b, 2))

    def agg(sc, b, key):
        g = groups.get((sc, b), [])
        return med([x[key] for x in g]), g

    L.append("## Per scenario and build (median over repetitions; min..max in brackets)\n")
    L.append("| scenario | build | reps | avg FPS | median ms | p99 ms | 1% low FPS | 0.1% low FPS | >33 ms | client tick ms/frame | server tick ms | entities |")
    L.append("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for sc in scenarios:
        for b in builds:
            g = groups.get((sc, b))
            if not g:
                continue
            fps = [x["avg_fps"] for x in g]
            rng = f" ({min(fps):.0f}..{max(fps):.0f})" if len(g) > 1 else ""
            L.append(f"| {sc} | {b} | {len(g)} | {fmt(med(fps), 0)}{rng} | {fmt(agg(sc, b, 'median_ms')[0], 2)} | "
                     f"{fmt(agg(sc, b, 'p99_ms')[0], 2)} | {fmt(agg(sc, b, 'low1_fps')[0], 0)} | {fmt(agg(sc, b, 'low01_fps')[0], 0)} | "
                     f"{fmt(agg(sc, b, 'over33')[0], 0)} | {fmt(agg(sc, b, 'client_tick_ms_per_frame')[0], 3)} | "
                     f"{fmt(agg(sc, b, 'server_tick_ms')[0], 2)} | {fmt(agg(sc, b, 'entities')[0], 0)} |")
    L.append("")

    if "pre" in builds and "post" in builds:
        L.append("## Post-trait vs pre-trait (median of reps; negative FPS / positive ms = post is slower)\n")
        L.append("| scenario | avg FPS | median frame ms | p99 ms | 1% low FPS | client tick | server tick | noise (pre spread) |")
        L.append("|---|---|---|---|---|---|---|---|")
        for sc in scenarios:
            if (sc, "pre") not in groups or (sc, "post") not in groups:
                continue
            pre_fps = [x["avg_fps"] for x in groups[(sc, "pre")]]
            noise = f"{(max(pre_fps) / min(pre_fps) - 1) * 100:.1f}%" if len(pre_fps) > 1 else "1 rep"
            row = [sc]
            for key in ("avg_fps", "median_ms", "p99_ms", "low1_fps", "client_tick_ms_per_frame", "server_tick_ms"):
                row.append(pchg(agg(sc, "post", key)[0], agg(sc, "pre", key)[0]))
            row.append(noise)
            L.append("| " + " | ".join(row) + " |")
        L.append("")

    pairs = [(ours, van) for ours, van in VANILLA_PAIR.items() if ours in scenarios and van in scenarios]
    if pairs:
        L.append("## Our creatures vs vanilla (same pen, grid, camera; FPS change vs the vanilla mob)\n")
        L.append("| ours | vanilla | build | ours FPS | vanilla FPS | diff | ours 1% low | vanilla 1% low |")
        L.append("|---|---|---|---|---|---|---|---|")
        for ours, van in pairs:
            for b in builds:
                if (ours, b) in groups and (van, b) in groups:
                    a, v = agg(ours, b, "avg_fps")[0], agg(van, b, "avg_fps")[0]
                    L.append(f"| {ours} | {van} | {b} | {fmt(a, 0)} | {fmt(v, 0)} | {pchg(a, v)} | "
                             f"{fmt(agg(ours, b, 'low1_fps')[0], 0)} | {fmt(agg(van, b, 'low1_fps')[0], 0)} |")
        L.append("")

    if "empty" in scenarios:
        L.append("## Cost per scenario relative to the empty scene (ms per frame added)\n")
        L.append("| scenario | " + " | ".join(builds) + " |")
        L.append("|---|" + "---|" * len(builds))
        for sc in scenarios:
            if sc == "empty":
                continue
            cells = []
            for b in builds:
                if (sc, b) in groups and ("empty", b) in groups:
                    cells.append(fmt(1000 / agg(sc, b, "avg_fps")[0] - 1000 / agg("empty", b, "avg_fps")[0], 2))
                else:
                    cells.append("-")
            L.append(f"| {sc} | " + " | ".join(cells) + " |")
        L.append("")

    hunts = [r for r in main_runs if r["scenario"] in HUNTS]
    if hunts:
        L.append("## Hunting check (prey hurt by the end of the 60 s; spit projectiles in flight on average)\n")
        for r in hunts:
            L.append(f"- {r['build']} r{r['rep']} {r['scenario']}: prey hurt {fmt(r.get('prey_hurt_end', math.nan), 0)}/30"
                     + (f", projectiles {fmt(r.get('projectiles_mean', math.nan), 1)}" if r["scenario"] == "albino_prey" else ""))
        L.append("")

    rides = [r for r in main_runs if r["scenario"].startswith("ride_")]
    if rides:
        L.append("## Riding\n")
        for r in rides:
            L.append(f"- {r['build']} r{r['rep']} {r['scenario']}: {fmt(r['avg_fps'], 0)} FPS, 1% low {fmt(r['low1_fps'], 0)}, "
                     f"mount speed {fmt(r.get('ride_speed_bps', math.nan), 1)} blocks/s, riding {r.get('riding_s', '?')}/{r.get('seconds', '?')} s")
        L.append("")

    packed = [r for r in runs if r["kind"] == "pack"]
    if packed:
        pg = {}
        for r in packed:
            pg.setdefault((r["scenario"], r["build"]), []).append(r)
        L.append("## Resource pack vs none (same session; median of reps)\n")
        L.append("| scenario | build | reps | FPS without | FPS with pack | change | median ms without | with |")
        L.append("|---|---|---|---|---|---|---|---|")
        for (sc, b), g in sorted(pg.items()):
            base = groups.get((sc, b), [])
            f0, f1 = med([x["avg_fps"] for x in base]), med([x["avg_fps"] for x in g])
            m0, m1 = med([x["median_ms"] for x in base]), med([x["median_ms"] for x in g])
            L.append(f"| {sc} | {b} | {len(g)} | {fmt(f0, 1)} | {fmt(f1, 1)} | {pchg(f1, f0)} | {fmt(m0, 2)} | {fmt(m1, 2)} |")
        L.append("")

    half = [r for r in runs if r["kind"] == "half"]
    if half:
        L.append("## Half-size window (CPU- or GPU-bound?)\n")
        L.append("If FPS barely changes at a quarter of the pixels, the frame is CPU-bound (ticking, animation, "
                 "vertex building) and GPU fill rate is not the limit.\n")
        for r in half:
            full = groups.get((r["scenario"], r["build"]))
            base = med([x["avg_fps"] for x in full]) if full else math.nan
            L.append(f"- {r['build']} {r['scenario']}: {r['framebuffer']} {fmt(r['avg_fps'], 0)} FPS vs full size {fmt(base, 0)} FPS ({pchg(r['avg_fps'], base)})")
        L.append("")

    jfrs = []
    for d in dirs:
        jfrs += glob.glob(os.path.join(d, "**", "*.jfr"), recursive=True)
    if jfrs:
        L.append("## JFR recordings\n")
        for j in sorted(jfrs):
            L.append(f"- {os.path.relpath(j)} ({os.path.getsize(j) / 1e6:.1f} MB)")
        L.append("")

    report = "\n".join(L)
    with open(os.path.join(out_dir, "analysis.md"), "w", encoding="utf-8") as f:
        f.write(report)
    print(report)


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    main(sys.argv[1:])
