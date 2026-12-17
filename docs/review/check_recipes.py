"""在仓库任意目录运行 python3 docs/review/check_recipes.py。仅依赖 Python 标准库。"""
from pathlib import Path
import json
from itertools import combinations_with_replacement
import re

ROOT = Path(__file__).resolve().parent
data = json.loads((ROOT / "recipes.candidate.json").read_text(encoding="utf-8"))
tiers = data["tiers"]
base = set(tiers[0])
ids = [key for tier in tiers for key in tier]
known = set(ids)
primary, alternate = data["primary"], data["alternate"]
rules = primary + alternate
milestones = data["milestones"]


def require(valid, message):
    if not valid:
        raise ValueError(message)


def key(a, b):
    return tuple(sorted((a, b)))


def closure(rows):
    seen = base.copy()
    waves = []
    while True:
        new = {c for a, b, c in rows if a in seen and b in seen} - seen
        if not new:
            return seen, waves
        waves.append(sorted(new))
        seen.update(new)


require([len(t) for t in tiers] == [4, 10, 10, 8, 8], "tier sizes")
require(len(ids) == len(known) == 40, "duplicate id")
require(base == {"water", "earth", "fire", "wind"}, "base set")
require(all(re.fullmatch(r"[a-z][a-z0-9_]*", k) for k in ids), "invalid id")
require(len(primary) == 36 and len(alternate) == 24, "rule count")
require({c for a, b, c in primary} == known - base, "primary outputs")
table = {}
parents = {i: set() for i in ids}
for a, b, c in rules:
    require({a, b, c} <= known and c not in base, f"invalid rule {(a,b,c)}")
    require(key(a, b) not in table, f"duplicate pair {a} {b}")
    table[key(a, b)] = c
    parents[c].update((a, b))

# 对所有边做拓扑剥离，能从 Base 扩展并不代表没有旁路回环。
pending = known.copy()
while pending:
    ready = {i for i in pending if not (parents[i] & pending)}
    require(ready, f"cycle in {pending}")
    pending -= ready

pairs = list(combinations_with_replacement(sorted(known), 2))
for a, b in pairs:
    require(table.get(key(a, b)) == table.get(key(b, a)), "asymmetry")
hits = sum(key(a, b) in table for a, b in pairs)
require((len(pairs), hits) == (820, 60), "pair partition")
print(f"unordered {len(pairs)} | valid {hits} | misses {len(pairs)-hits} | DAG ok")
for label, rows in [("primary", primary), ("all", rules)]:
    seen, waves = closure(rows)
    require(seen == known, f"{label} unreachable {known - seen}")
    print(label, len(seen), "wave sizes", [len(w) for w in waves])

# 从当前 DESIGN 读取原列举配方，允许日后设计文档继续增加条目。
design = (ROOT.parent / "DESIGN.md").read_text(encoding="utf-8")
examples = re.findall(r"`([a-z_]+) \+ ([a-z_]+) = ([a-z_]+)`", design)
for a, b, c in examples:
    require(table.get(key(a, b)) == c, f"DESIGN mismatch {a} + {b}")
print("DESIGN examples", len(examples), "reachable", len(closure(examples)[0]))

opened = base.copy()
require(data["sliceCount"] == 12 and len(set(milestones)) == len(milestones) == 7,
        "slice or milestone count")
for a, b, c in primary[:data["sliceCount"]]:
    require(a in opened and b in opened and c not in opened, f"slice blocked at {c}")
    opened.add(c)
require(set(milestones) <= opened and len(opened) == 16, "incomplete slice")
print("slice", len(opened), "stages", 1 + len(milestones), "incl. empty world")
print("two copies:", sorted(a for a, b, c in rules if a == b))
