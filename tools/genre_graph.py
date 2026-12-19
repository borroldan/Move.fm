"""Builds the genre map the home page recommends from (app/src/main/assets/genre_graph.json).

Usage: python tools/genre_graph.py CACHE_DIR [OUTPUT]

Sources, all read once here, never by the app:
- MusicBrainz: the list of genres (their names are what the app searches artists by).
- Wikidata (CC0): how genres relate (subclass of, influenced by, ...), linked to MusicBrainz genres by
  property P8052 and to Discogs styles and genres by P9219 and P9218; and the genres of every artist
  that has a MusicBrainz ID, which show which genres the same artists play (co-occurrence).

Answers are kept in CACHE_DIR, so a second run needs no requests. A first run takes a few minutes.

Names are matched by norm(), which must stay the same as GenreGraph.norm in the app.
"""
import gzip
import http.client
import json
import math
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict

UA = "MoveFm-dev/0.1 ( https://github.com/ )"
MB = "https://musicbrainz.org/ws/2/"
WDQS = "https://query.wikidata.org/sparql?format=json&query="

# Base length of an edge by kind of relation; shorter is closer.
TAXONOMY = 1.0   # subclass of, part of, has part, based on, derivative work
SAME = 0.5       # partially coincident with, said to be the same as
INFLUENCE = 1.5  # influenced by, inspired by, follows, followed by
NAME = 1.0       # "dark ambient" is a kind of "ambient"
# Co-occurrence: shared artists / sqrt(artists of A x artists of B), from CO_MIN up. The edge is
# CO_LONGEST long at CO_MIN and shortens linearly to CO_SHORTEST at CO_CLOSE.
CO_MIN, CO_CLOSE = 0.05, 0.15
CO_LONGEST, CO_SHORTEST = 2.0, 1.0
WIKIDATA_EDGES = {
    "P279": TAXONOMY, "P361": TAXONOMY, "P527": TAXONOMY, "P144": TAXONOMY, "P4969": TAXONOMY,
    "P1382": SAME, "P460": SAME,
    "P737": INFLUENCE, "P941": INFLUENCE, "P155": INFLUENCE, "P156": INFLUENCE,
}
MIN_SAMPLE = 10  # genres with fewer artists say nothing reliable about co-occurrence
MIN_SHARED = 5   # and pairs need at least this many shared artists
# Passing through a genre costs HOP, so direct relations win over chains, and broad genres (rock
# has hundreds of neighbours) say little about closeness, so they cost more: 0.5 per doubling of the
# degree above HUB_FREE neighbours, at most HUB_MAX. The app charges half of it at the user's own genres.
HOP = 0.25
HUB_FREE = 8
HUB_MAX = 2.0
# Wikidata items that group music by place ("music of Norway", "Canterbury scene") are not genres:
# passing through them would join unrelated genres of one country, so it costs PLACE_PASS. They stay,
# because many regional genres are linked to nothing else.
PLACE = re.compile(r"^(music|musical culture) (of|in) |\bscene\b", re.IGNORECASE)
PLACE_PASS = 3.0
# A genre that no relation joins to the rest is attached to the "music of ..." node of its country of
# origin (Wikidata P495), as a last resort; passing through that node already costs PLACE_PASS.
COUNTRY = 2.0
# MusicBrainz "genres" that are not music; kept in the map, but never recommended (artist count -1).
NOT_MUSIC = {
    "adhan", "asmr", "audio documentary", "audio drama", "comedy", "football chant", "guided meditation",
    "interview", "lecture", "poetry", "sermon", "sketch comedy", "sound effects", "speech", "spoken word",
    "standup comedy",
}

# Wikidata names some genres differently; the same table is in the app (GenreRules.SAME_GENRE).
SAME_GENRE = {"rock music": "rock", "pop music": "pop", "country music": "country", "folk music": "folk"}


def norm(name):
    """Lower case, '&' read as 'and', anything but letters and digits as one space."""
    s = name.strip().lower()
    s = SAME_GENRE.get(s, s).replace("&", " and ")
    return " ".join(re.sub(r"[^\w]+", " ", s, flags=re.UNICODE).replace("_", " ").split())


def fetch(url, cache, accept="application/json", gap=1.1):
    if os.path.exists(cache):
        with open(cache, encoding="utf-8") as f:
            return json.load(f)
    wait = 5
    for attempt in range(8):
        time.sleep(gap)
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": accept, "Accept-Encoding": "gzip"})
            with urllib.request.urlopen(req, timeout=120) as response:
                body = response.read()
                if response.headers.get("Content-Encoding") == "gzip":
                    body = gzip.decompress(body)
            data = json.loads(body)
            break
        except urllib.error.HTTPError as e:
            if e.code not in (429, 500, 502, 503, 504):
                raise
            print(f"  busy ({e.code}), waiting {wait}s", flush=True)
        except (ValueError, OSError, http.client.HTTPException) as e:
            # A cut-off answer: ask again.
            print(f"  incomplete answer ({e.__class__.__name__}), waiting {wait}s", flush=True)
        time.sleep(wait)
        wait = min(wait * 2, 120)
    else:
        raise SystemExit(f"no answer from {url[:80]}")
    tmp = cache + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
    os.replace(tmp, cache)
    return data


def sparql(query, cache):
    rows = fetch(WDQS + urllib.parse.quote(query), cache, "application/sparql-results+json", gap=2)
    return [{k: v["value"].rsplit("/", 1)[-1] if v["value"].startswith("http://www.wikidata.org/entity/") else v["value"]
             for k, v in row.items()} for row in rows["results"]["bindings"]]


def mb_genres(cache):
    genres, offset = [], 0
    while True:
        page = fetch(f"{MB}genre/all?fmt=json&limit=100&offset={offset}", os.path.join(cache, f"mb_genres_{offset}.json"))
        genres += page["genres"]
        offset += 100
        if offset >= page["genre-count"]:
            return genres


def main():
    cache = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "genre_graph.json")
    os.makedirs(cache, exist_ok=True)

    print("MusicBrainz genres", flush=True)
    genres = mb_genres(cache)
    mb_name = {g["id"]: g["name"] for g in genres}
    print(f"  {len(mb_name)}")

    print("Wikidata genres and links", flush=True)
    items = sparql("""SELECT ?i ?mb ?ds ?dg ?l WHERE {
      { ?i wdt:P8052 ?mb } UNION { ?i wdt:P9219 ?ds } UNION { ?i wdt:P9218 ?dg } UNION { ?i wdt:P31 wd:Q188451 }
      OPTIONAL { ?i rdfs:label ?l FILTER(LANG(?l) = "en") } }""", os.path.join(cache, "wd_items.json"))
    alt = sparql("""SELECT ?i ?a WHERE { ?i wdt:P8052 [] ; skos:altLabel ?a FILTER(LANG(?a) = "en") }""",
                 os.path.join(cache, "wd_alt.json"))
    edges_wd = []
    for prop, length in WIKIDATA_EDGES.items():
        rows = sparql(f"""SELECT ?a ?b WHERE {{ {{ ?a wdt:P31 wd:Q188451 }} UNION {{ ?a wdt:P8052 [] }} UNION {{ ?a wdt:P9219 [] }}
          ?a wdt:{prop} ?b }}""", os.path.join(cache, f"wd_{prop}.json"))
        edges_wd += [(r["a"], r["b"], length, prop) for r in rows]
        print(f"  {prop}: {len(rows)}")

    # Nodes: every MusicBrainz genre, merged with the Wikidata items that link to it; other Wikidata
    # genres only connect them.
    parent = {}

    def find(x):
        parent.setdefault(x, x)
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    def union(a, b):
        ra, rb = find(a), find(b)
        if ra != rb:
            # Keep a MusicBrainz genre as the representative.
            if rb.startswith("mb:"):
                ra, rb = rb, ra
            parent[rb] = ra

    labels, discogs = {}, defaultdict(set)
    wd_items = set()
    for r in items:
        q = "wd:" + r["i"]
        wd_items.add(q)
        find(q)
        if "l" in r:
            labels[q] = r["l"]
        if r.get("mb") in mb_name:
            union("mb:" + r["mb"], q)
        for key in ("ds", "dg"):
            if key in r:
                discogs[q].add(r[key])
    for gid in mb_name:
        find("mb:" + gid)
    linked = defaultdict(set)
    for r in items:
        if r.get("mb") in mb_name:
            linked[find("wd:" + r["i"])].add(r["i"])

    names = defaultdict(dict)  # node -> norm(name) -> priority (lower wins)

    def add_name(node, name, priority):
        k = norm(name)
        if k and (k not in names[node] or names[node][k] > priority):
            names[node][k] = priority

    for gid, name in mb_name.items():
        add_name(find("mb:" + gid), name, 0)
    for q, label in labels.items():
        add_name(find(q), label, 1)
    for q, slugs in discogs.items():
        for s in slugs:
            add_name(find(q), s, 2)
            add_name(find(q), s.replace("-", " "), 2)
    for r in alt:
        add_name(find("wd:" + r["i"]), r["a"], 3)

    edges = {}  # (a, b) sorted -> (length, kind)

    def add_edge(a, b, length, kind):
        a, b = find(a), find(b)
        if a == b:
            return
        key = (a, b) if a < b else (b, a)
        if key not in edges or edges[key][0] > length:
            edges[key] = (length, kind)

    for a, b, length, prop in edges_wd:
        if "wd:" + a in wd_items and "wd:" + b in wd_items:
            add_edge("wd:" + a, "wd:" + b, length, prop)

    print("Wikidata artists and their genres", flush=True)
    pairs = sparql("""SELECT ?a ?g WHERE { ?a wdt:P434 [] ; wdt:P136 ?g . ?g wdt:P8052 [] }""",
                   os.path.join(cache, "wd_artist_genres.json"))
    by_artist = defaultdict(set)
    for r in pairs:
        if "wd:" + r["g"] in wd_items:
            by_artist[r["a"]].add(find("wd:" + r["g"]))
    artists_of = defaultdict(int)
    co = defaultdict(lambda: defaultdict(int))
    for genres in by_artist.values():
        for g in genres:
            artists_of[g] += 1
            for other in genres:
                if other != g:
                    co[g][other] += 1
    print(f"  {len(pairs)} genres of {len(by_artist)} artists")
    for g, counts in co.items():
        for other, c in counts.items():
            if g > other or c < MIN_SHARED or min(artists_of[g], artists_of[other]) < MIN_SAMPLE:
                continue
            cosine = c / math.sqrt(artists_of[g] * artists_of[other])
            if cosine >= CO_MIN:
                closeness = min(1.0, (cosine - CO_MIN) / (CO_CLOSE - CO_MIN))
                add_edge(g, other, CO_LONGEST - (CO_LONGEST - CO_SHORTEST) * closeness, "co")
    tagged = {n[3:]: c for n, c in artists_of.items() if n.startswith("mb:")}

    # Names: "dark ambient" and "j-pop" are kinds of "ambient" and "pop"; in Spanish and Portuguese
    # names the genre comes first ("cumbia sanjuanera", "samba-canção").
    by_norm = {norm(n): gid for gid, n in mb_name.items()}
    known = {k: find("mb:" + gid) for k, gid in by_norm.items()}
    for k, node in list(known.items()):
        words = k.split()
        heads = [" ".join(words[cut:]) for cut in range(1, len(words))] + [" ".join(words[:cut]) for cut in range(len(words) - 1, 0, -1)]
        for head in heads:
            if head in known and known[head] != node:
                add_edge(node, known[head], NAME, "name")
                break

    # Drop connector nodes that connect nothing: no MusicBrainz name and at most one neighbour.
    adj = defaultdict(set)
    for a, b in edges:
        adj[a].add(b)
        adj[b].add(a)
    nodes = {find(x) for x in parent}
    changed = True
    while changed:
        changed = False
        for n in list(nodes):
            if not n.startswith("mb:") and len(adj[n]) <= 1:
                for m in adj[n]:
                    adj[m].discard(n)
                adj.pop(n, None)
                nodes.discard(n)
                changed = True
    edges = {k: v for k, v in edges.items() if k[0] in nodes and k[1] in nodes}

    place = {find("wd:" + r["i"]) for r in items if PLACE.search(r.get("l", "")) and r.get("mb") not in mb_name}

    def components():
        seen, parts = set(), []
        for n in nodes:
            if n in seen:
                continue
            part, stack = set(), [n]
            seen.add(n)
            while stack:
                x = stack.pop()
                part.add(x)
                for y in adj[x]:
                    if y not in seen:
                        seen.add(y)
                        stack.append(y)
            parts.append(part)
        return sorted(parts, key=len, reverse=True)

    print("Countries of genres outside the main part", flush=True)
    origins = sparql("""SELECT ?i ?c WHERE { ?i wdt:P8052 [] ; wdt:P495 ?cItem . ?cItem rdfs:label ?c FILTER(LANG(?c) = "en") }""",
                     os.path.join(cache, "wd_P495.json"))
    parts = components()
    main_part = parts[0]
    place_by_name = {k: n for n in place if n in main_part for k in names[n]}
    country_of = defaultdict(set)
    for r in origins:
        country_of[find("wd:" + r["i"])].add(r["c"])
    attached = 0
    for part in parts[1:]:
        for n in part:
            for c in sorted(country_of.get(n, [])):
                target = place_by_name.get(norm("music of " + c)) or place_by_name.get(norm("music of the " + c))
                if target:
                    add_edge(n, target, COUNTRY, "country")
                    adj[n].add(target)
                    adj[target].add(n)
                    attached += 1
    print(f"  attached {attached}")

    def passing(node):
        if node in place:
            return PLACE_PASS
        return HOP + min(HUB_MAX, 0.5 * math.log2(max(len(adj[node]), HUB_FREE) / HUB_FREE))

    # Output: nodes as [shown name, Wikidata artists (-1: never recommended), passing cost x 10,
    # Wikidata items, other names]; edges as [a, b, length x 10].
    order = sorted(nodes, key=lambda n: (not n.startswith("mb:"), min(names[n], key=lambda k: (names[n][k], k)) if names[n] else n))
    index = {n: i for i, n in enumerate(order)}
    alias_owner = defaultdict(set)
    for n in order:
        for k in names[n]:
            alias_owner[k].add(n)
    out_nodes = []
    for n in order:
        own = sorted(names[n], key=lambda k: (names[n][k], k))
        # An alias that several genres share is kept only by the one for which it is the best name.
        kept = [k for k in own if len(alias_owner[k]) == 1 or names[n][k] == min(names[m][k] for m in alias_owner[k])
                and sum(1 for m in alias_owner[k] if names[m][k] == names[n][k]) == 1]
        shown = mb_name[n[3:]] if n.startswith("mb:") else (labels.get(n) or (own[0] if own else n))
        artists = tagged.get(n[3:], 0) if n.startswith("mb:") and mb_name[n[3:]] not in NOT_MUSIC else -1
        # The Wikidata items whose artists the app asks for (those linked to the MusicBrainz genre).
        items_of = " ".join(sorted(linked.get(n, []))) if artists >= 0 else ""
        out_nodes.append([shown, artists, round(passing(n) * 10), items_of] + [k for k in kept if k != norm(shown)])
    out_edges = []
    for (a, b), (length, kind) in sorted(edges.items(), key=lambda e: (index[e[0][0]], index[e[0][1]])):
        out_edges.append([index[a], index[b], round(length * 10)])
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"v": 3, "nodes": out_nodes, "edges": out_edges}, f, ensure_ascii=False, separators=(",", ":"))

    # Report.
    mb_nodes = [n for n in nodes if n.startswith("mb:")]
    seen, comp = set(), []
    for n in mb_nodes:
        if n in seen:
            continue
        stack, size = [n], 0
        seen.add(n)
        while stack:
            x = stack.pop()
            size += x.startswith("mb:")
            for y in adj[x]:
                if y not in seen:
                    seen.add(y)
                    stack.append(y)
        comp.append(size)
    kinds = defaultdict(int)
    for length, kind in edges.values():
        kinds[kind] += 1
    print(f"nodes {len(nodes)} (MusicBrainz {len(mb_nodes)}), edges {len(edges)} {dict(kinds)}")
    print(f"MusicBrainz genres in the largest connected part: {max(comp)} of {len(mb_nodes)}; isolated: {comp.count(1)}")
    print(f"written {out} ({os.path.getsize(out) // 1024} KB)")


if __name__ == "__main__":
    main()
