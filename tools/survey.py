#!/usr/bin/env python3
"""Reads what the survey wrote (tools/survey.sh) and prints, per biome: ground shares, patches, slopes, water, wood and ore."""
import sys
from collections import Counter, defaultdict
from pathlib import Path
import numpy as np
from scipy import ndimage

RUN = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent / "run-worldtest/out"
NAMES = (RUN / "names.csv").read_text().split()
STRIPES = ("terracotta", "orange_terracotta", "yellow_terracotta", "brown_terracotta", "red_terracotta", "white_terracotta", "light_gray_terracotta")


def plots():
    lines = (RUN / "plots.csv").read_text().split("\n")
    i = 0
    while i < len(lines) and lines[i]:
        _, title, n, x0, z0, ms = lines[i].split(",")
        n = int(n)
        yield title, int(ms), np.array([l.split(",") for l in lines[i + 1:i + 1 + n * n]], int).reshape(n, n, 9), (int(x0), int(z0))
        i += 1 + n * n


def patches(a, ok):
    """Largest patch of one block as a share of the plot, share of the ground in scraps under 6 blocks, and share of neighbours that differ."""
    big, scraps = 0, 0
    for v in np.unique(a[ok]):
        lab, k = ndimage.label((a == v) & ok)
        size = np.bincount(lab.ravel())[1:]
        big, scraps = max(big, size.max()), scraps + size[size < 6].sum()
    pairs = [(a[1:] != a[:-1])[ok[1:] & ok[:-1]], (a[:, 1:] != a[:, :-1])[ok[:, 1:] & ok[:, :-1]]]
    return big / ok.sum(), scraps / ok.sum(), np.concatenate(pairs).mean()


def walk(h):
    """Share of the plot that can be reached from its best starting point, one block up at a time and three down."""
    n = h.shape[0]; seen = np.zeros(h.shape, bool); best = 0
    for s in range(0, n * n, 97):
        if seen.flat[s]: continue
        now = np.zeros(h.shape, bool); now.flat[s] = True; todo = [divmod(s, n)]
        while todo:
            z, x = todo.pop()
            for a, b in ((z + 1, x), (z - 1, x), (z, x + 1), (z, x - 1)):
                if 0 <= a < n and 0 <= b < n and not now[a, b] and -3 <= h[a, b] - h[z, x] <= 1: now[a, b] = True; todo.append((a, b))
        seen |= now; best = max(best, now.sum())
    return best / (n * n)


def main():
    by = defaultdict(list)
    for title, ms, a, at in plots(): by[title.split("#")[0]].append((ms, a, at))
    for b, found in sorted(by.items()):
        ground, look, rows, chunks, cactus = Counter(), Counter(), [], 0, 0
        for ms, a, _ in found:
            here = a[..., 8] == NAMES.index(b) if b in NAMES else np.ones(a.shape[:2], bool)
            dry = here & (a[..., 4] == 0)
            ground.update(NAMES[v] for v in a[..., 1][dry]); look.update(NAMES[v] for v in a[..., 2][dry])
            h = a[..., 0]; step = np.maximum(abs(np.diff(h, axis=0))[:, :-1], abs(np.diff(h, axis=1))[:-1])
            lab, k = ndimage.label(ndimage.binary_dilation(a[..., 6] >= 3, iterations=2))
            rocks = [int(a[..., 6][lab == i + 1].sum()) for i in range(k)]
            rows.append((*patches(a[..., 2], dry), (step > 1).mean(), (step > 3).mean(), walk(h), (here & (a[..., 4] == 1)).sum() / here.sum(), a[..., 5].sum(),
                         sum(r > 25 for r in rocks), ms))
            chunks += (a.shape[0] // 16) ** 2
            cactus += (a[..., 3] == NAMES.index("cactus")).sum() if "cactus" in NAMES else 0
        def top(c): t = sum(c.values()); return " ".join(f"{k} {v / t:.0%}" for k, v in c.most_common(7) if v / t >= 0.01)
        m, total = np.mean(rows, axis=0), np.sum(rows, axis=0)
        print(f"\n{b} ({len(found)} plots)\n  ground: {top(ground)}")
        if look != ground: print(f"  seen:   {top(look)}")
        print(f"  largest patch {m[0]:.0%}, scraps {m[1]:.1%}, edges {m[2]:.1%} | steps over 1 {m[3]:.1%}, over 3 {m[4]:.1%}, walkable {m[5]:.0%} | wet {m[6]:.0%}"
              f" | cactus {cactus / chunks * 100:.0f}/100 chunks | logs {total[7] / chunks:.1f}/chunk, boulders and spires {total[8] / chunks * 100:.1f}/100 chunks | {total[9] / chunks:.0f} ms/chunk")
    lines = (RUN / "map.csv").read_text().split()
    n, step, half = map(int, lines[0].split(","))
    m = np.array(lines[1:]).reshape(n, n)
    wet = np.char.endswith(m, "river") | np.char.endswith(m, "shallows") | np.char.endswith(m, "deep")
    trees = np.isin(m, ["tan_basin", "umber_fen", "rust_basin", "scarlet_fen", "frost_steppe", "frozen_basin", "frozen_fen", "blighted_waste"])
    to_water, to_trees = (ndimage.distance_transform_edt(~w) * step for w in (wet, trees))
    print("\nblocks to open water and to a biome with trees (middle, worst twentieth)")
    for b in np.unique(m[~wet]):
        w, t = to_water[m == b], to_trees[m == b]
        print(f"  {b:17s} water {np.median(w):4.0f} {np.percentile(w, 95):4.0f}   trees {np.median(t):4.0f} {np.percentile(t, 95):4.0f}   {(m == b).mean():.1%} of the map")
    for title, ms, a, at in plots():
        if title != "spawn": continue
        n = a.shape[0]; zz, xx = np.mgrid[:n, :n]; d = np.hypot(zz - n / 2, xx - n / 2)
        def near(mask): return f"{d[mask].min():.0f}" if mask.any() else f"none in {n // 2}"
        living = np.isin(a[..., 3], [i for i, k in enumerate(NAMES) if k.endswith("_leaves")])
        print(f"\nblocks from spawn: tree {near(living)}, water {near(a[..., 4] == 1)}, ore in view {near(a[..., 7] > 1)}; walkable {walk(a[..., 0]):.0%}")


main()
