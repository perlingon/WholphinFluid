#!/usr/bin/env python3
"""Generate review snippets (consensus, mood, heads-up, trivia, awards) for
new films and series in a Jellyfin library.

For each movie/series that has no <wholphinfluid> block in its .nfo yet:
  1. fetch trivia candidates from IMDb and award data from Wikidata,
  2. ask Claude to write the texts following brief.md,
  3. write a <wholphinfluid> block into the .nfo (source of truth; Jellyfin
     keeps unknown elements when it rewrites an nfo), and
  4. write <out>/movie/<tmdb>.json or <out>/tv/<tmdb>.json for the app.

Run it from cron or a systemd timer. See README.md.
"""

from __future__ import annotations

import argparse
import datetime as dt
import html
import json
import logging
import math
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

try:
    import anthropic
except ImportError:  # --test-trivia works without it
    anthropic = None

HERE = Path(__file__).resolve().parent
BLOCK_TAG = "wholphinfluid"
FORMAT_VERSION = 1
MODEL = "claude-opus-5-5"
UA_BROWSER = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0 Safari/537.36"
)
UA_SCRIPT = "WholphinFluid-review-snippets/1.0"

log = logging.getLogger("snippets")


# --------------------------------------------------------------------------
# Config
# --------------------------------------------------------------------------

class Config:
    def __init__(self) -> None:
        env = os.environ
        self.jellyfin_url = env.get("JELLYFIN_URL", "http://localhost:8096").rstrip("/")
        self.jellyfin_key = env.get("JELLYFIN_API_KEY", "")
        self.out_dir = Path(env.get("SNIPPETS_OUT_DIR", str(HERE / "out")))
        # "jellyfin_prefix=local_prefix;..." when the script sees the media
        # under another path than Jellyfin does (e.g. Docker).
        self.path_map = [
            tuple(p.split("=", 1)) for p in env.get("SNIPPETS_PATH_MAP", "").split(";") if "=" in p
        ]
        self.retry_unknown_days = int(env.get("SNIPPETS_RETRY_UNKNOWN_DAYS", "30"))
        self.trivia_candidates = int(env.get("SNIPPETS_TRIVIA_CANDIDATES", "40"))
        self.trivia_min_interest = float(env.get("SNIPPETS_TRIVIA_MIN_INTEREST", "0.6"))
        self.trivia_max_words = int(env.get("SNIPPETS_TRIVIA_MAX_WORDS", "40"))
        # Longer candidates are kept and shortened by Claude to trivia_max_words;
        # this only drops essays that can't be cut down without losing the point.
        self.trivia_max_source_words = int(env.get("SNIPPETS_TRIVIA_MAX_SOURCE_WORDS", "150"))
        self.trivia_max_links = int(env.get("SNIPPETS_TRIVIA_MAX_LINKS", "3"))
        self.trivia_prominent_min = int(env.get("SNIPPETS_TRIVIA_PROMINENT_MIN", "3"))
        self.trivia_prominent_share = float(env.get("SNIPPETS_TRIVIA_PROMINENT_SHARE", "0.08"))
        self.trivia_prominent_boost = float(env.get("SNIPPETS_TRIVIA_PROMINENT_BOOST", "2.5"))
        self.trivia_vote_weight = float(env.get("SNIPPETS_TRIVIA_VOTE_WEIGHT", "0.6"))
        # e.g. SNIPPETS_TRIVIA_KIND_BOOSTS='{"hidden_detail": 5}' to override some
        self.trivia_kind_boosts = {**default_kind_boosts(),
                                   **json.loads(env.get("SNIPPETS_TRIVIA_KIND_BOOSTS", "{}"))}
        self.effort = env.get("SNIPPETS_EFFORT", "medium")

    def local_path(self, path: str) -> Path:
        for remote, local in self.path_map:
            if path.startswith(remote):
                return Path(local + path[len(remote):])
        return Path(path)


# --------------------------------------------------------------------------
# HTTP helpers
# --------------------------------------------------------------------------

def http_get(url: str, headers: dict[str, str] | None = None, timeout: int = 30) -> bytes:
    req = urllib.request.Request(url, headers=headers or {})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read()


def http_post_json(url: str, body: dict, headers: dict[str, str] | None = None) -> dict:
    data = json.dumps(body).encode()
    h = {"Content-Type": "application/json", **(headers or {})}
    req = urllib.request.Request(url, data=data, headers=h, method="POST")
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read())


# --------------------------------------------------------------------------
# Jellyfin
# --------------------------------------------------------------------------

def jellyfin_items(cfg: Config, item_id: str | None = None) -> list[dict]:
    params = {
        "Recursive": "true",
        "IncludeItemTypes": "Movie,Series",
        "Fields": "ProviderIds,Path,Overview,Genres,DateCreated,People",
        "SortBy": "DateCreated",
        "SortOrder": "Descending",
    }
    if item_id:
        params["Ids"] = item_id
    url = f"{cfg.jellyfin_url}/Items?{urllib.parse.urlencode(params)}"
    headers = {"Authorization": f'MediaBrowser Token="{cfg.jellyfin_key}"'}
    return json.loads(http_get(url, headers)).get("Items", [])


def nfo_path(cfg: Config, item: dict) -> Path | None:
    path = item.get("Path")
    if not path:
        return None
    p = cfg.local_path(path)
    if item["Type"] == "Series":
        candidates = [p / "tvshow.nfo"]
    else:
        candidates = [p.with_suffix(".nfo"), p.parent / "movie.nfo"]
    for c in candidates:
        if c.is_file():
            return c
    return None


# --------------------------------------------------------------------------
# NFO block
# --------------------------------------------------------------------------

BLOCK_RE = re.compile(rf"\s*<{BLOCK_TAG}\b[^>]*?(/>|>.*?</{BLOCK_TAG}>)", re.S)


def read_nfo(path: Path) -> tuple[str, bool]:
    raw = path.read_bytes()
    bom = raw.startswith(b"\xef\xbb\xbf")
    return raw.decode("utf-8-sig"), bom


def existing_block(path: Path) -> ET.Element | None:
    text, _ = read_nfo(path)
    m = BLOCK_RE.search(text)
    if not m:
        return None
    try:
        return ET.fromstring(m.group(0).strip())
    except ET.ParseError:
        return None


def needs_work(block: ET.Element | None, cfg: Config) -> bool:
    if block is None:
        return True
    if block.get("skip") == "unknown":
        try:
            when = dt.date.fromisoformat(block.get("generated", "")[:10])
        except ValueError:
            return True
        return (dt.date.today() - when).days >= cfg.retry_unknown_days
    return False


def build_block(data: dict) -> str:
    el = ET.Element(BLOCK_TAG, {
        "version": str(FORMAT_VERSION),
        "generated": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "model": data.get("model", MODEL),
    })
    if data.get("skip"):
        el.set("skip", data["skip"])
    else:
        for key in ("label", "consensus", "mood", "headsup", "awards"):
            if data.get(key):
                ET.SubElement(el, key).text = data[key]
        if data.get("trivia"):
            tr = ET.SubElement(el, "trivia")
            for t in data["trivia"]:
                ET.SubElement(tr, "item").text = t
    ET.indent(el, space="  ", level=1)
    return "  " + ET.tostring(el, encoding="unicode")


def write_nfo_block(path: Path, data: dict) -> None:
    text, bom = read_nfo(path)
    text = BLOCK_RE.sub("", text)
    block = build_block(data)
    m = list(re.finditer(r"</(movie|tvshow)>\s*$", text))
    if not m:
        raise ValueError(f"no closing </movie> or </tvshow> in {path}")
    pos = m[-1].start()
    new = text[:pos].rstrip() + "\n" + block + "\n" + text[pos:]
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_bytes((b"\xef\xbb\xbf" if bom else b"") + new.encode("utf-8"))
    os.replace(tmp, path)


# --------------------------------------------------------------------------
# IMDb trivia
# --------------------------------------------------------------------------

def _strip_html(s: str) -> str:
    s = re.sub(r"<[^>]+>", "", s)
    return re.sub(r"\s+", " ", html.unescape(s)).strip()


def _first_text(node) -> str | None:
    """Find the trivia text inside a node of IMDb's page data."""
    if isinstance(node, dict):
        for key in ("plainText", "plaidHtml", "htmlContent", "markdown"):
            v = node.get(key)
            if isinstance(v, str) and v.strip():
                return _strip_html(v)
        for key in ("text", "displayableArticle", "body", "content"):
            if key in node:
                found = _first_text(node[key])
                if found:
                    return found
    elif isinstance(node, str) and node.strip():
        return _strip_html(node)
    return None


def _walk(node):
    if isinstance(node, dict):
        yield node
        for v in node.values():
            yield from _walk(v)
    elif isinstance(node, list):
        for v in node:
            yield from _walk(v)


def imdb_trivia(imdb_id: str) -> list[dict]:
    """Trivia items as {text, interested, voted, spoiler, category}.

    Uses the data IMDb embeds in its trivia page (__NEXT_DATA__). The same
    approach as github.com/gamontal/imdb-trivia, updated for the current site.
    """
    url = f"https://www.imdb.com/title/{imdb_id}/trivia/"
    page = http_get(url, {"User-Agent": UA_BROWSER, "Accept-Language": "en-US,en;q=0.9"}).decode(
        "utf-8", "replace")
    m = re.search(r'<script id="__NEXT_DATA__"[^>]*>(.*?)</script>', page, re.S)
    if not m:
        log.warning("IMDb page for %s has no __NEXT_DATA__; page layout changed?", imdb_id)
        return []
    data = json.loads(m.group(1))
    items: dict[str, dict] = {}
    for node in _walk(data):
        if "interestScore" not in node:
            continue
        text = _first_text(node)
        if not text:
            continue
        links = len(re.findall(r"<a\b", json.dumps(node.get("text", node))))
        score = node.get("interestScore") or {}
        cat = node.get("category") or {}
        cat_id = (cat.get("id") or cat.get("text") or "") if isinstance(cat, dict) else str(cat)
        spoiler = bool(node.get("isSpoiler")) or "spoiler" in str(cat_id).lower()
        items.setdefault(text, {
            "text": text,
            "interested": int(score.get("usersInterested") or 0),
            "voted": int(score.get("usersVoted") or 0),
            "spoiler": spoiler,
            "category": str(cat_id),
            "links": links,
        })
    return list(items.values())


def parse_pasted_trivia(text: str) -> list[dict]:
    """Trivia copied from the IMDb trivia page in a browser: each item is
    followed by "Helpful", the up votes and the down votes. Markdown links
    ([name](url)) are counted and stripped."""
    def num(x: str) -> int:
        x = x.strip().upper()
        return int(float(x[:-1]) * 1000) if x.endswith("K") else int(float(x))
    text = html.unescape(text)
    parts = re.split(r"\n?\s*Helpful\s*\n?\s*•\s*\n?\s*([\d.]+K?)\s*\n+\s*([\d.]+K?)\s*\n?", text)
    out = []
    for i in range(0, len(parts) - 2, 3):
        raw = parts[i].strip()
        if not raw:
            continue
        out.append({
            "text": re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", raw),
            "interested": num(parts[i + 1]),
            "voted": num(parts[i + 1]) + num(parts[i + 2]),
            "spoiler": False,
            "category": "",
            "links": len(re.findall(r"\]\(https?://", raw)),
        })
    return out


def people(item: dict, kind: str) -> list[str]:
    return [p["Name"] for p in item.get("People") or [] if p.get("Type") == kind and p.get("Name")]


def word_count(text: str) -> int:
    return len(text.split())


def first_sentence(text: str) -> str:
    """Up to the first . ! or ? that ends a sentence (not initials like "J.J.")."""
    for m in re.finditer(r"[.!?](?=\s+[A-Z\"'(]|\s*$)", text):
        before = text[: m.start() + 1]
        if re.search(r"(^|[\s.])[A-Z]\.$", before):  # an initial: "J." or "J.J."
            continue
        return before
    return text


def mentions(text: str, name: str) -> bool:
    parts = [name] + ([name.split()[-1]] if len(name.split()) > 1 else [])
    return any(re.search(rf"\b{re.escape(p)}\b", text) for p in parts)


def shorten_cast_names(text: str, cast: list[str]) -> str:
    """Rule: refer to cast members by surname only ("Austin Butler" -> "Butler")."""
    for name in sorted(cast, key=len, reverse=True):
        words = name.split()
        if len(words) > 1:
            text = re.sub(rf"\b{re.escape(name)}\b", words[-1], text)
    return text


# What a trivia is about. Claude sorts every trivia into one of these before
# ranking (classify_trivia); the boost says how much that kind is worth.
TRIVIA_KINDS = {
    "hidden_detail": "a hidden detail or easter egg you can look for yourself on the next watch "
                     "(like the hidden drawings in Disney films)",
    "theme": "says something about what the film is about, its themes or its world",
    "on_screen": "something you see or hear in the film: a line, a costume, a design, a location, music",
    "craft": "how something in the film was made: effects, sound, makeup, sets, camera, stunts",
    "production": "a behind-the-scenes story from making the film",
    "franchise": "lore or links to other films or episodes in the same franchise",
    "off_screen": "outside the film: release, box office, marketing, awards, casting rumours, private lives",
}


def default_kind_boosts() -> dict[str, float]:
    return {"hidden_detail": 4.0, "theme": 3.0, "on_screen": 2.5, "craft": 2.5,
            "production": 1.0, "franchise": 0.6, "off_screen": 0.4}


def classify_trivia(client, items: list[dict]) -> None:
    """Set item["kind"] for every trivia with one cheap Claude call."""
    if not items:
        return
    listing = "\n".join(f"{i}. {' '.join(it['text'].split()[:70])}" for i, it in enumerate(items))
    kinds = "\n".join(f"- {k}: {v}" for k, v in TRIVIA_KINDS.items())
    schema = {
        "type": "object",
        "properties": {"kinds": {"type": "array", "items": {
            "type": "object",
            "properties": {"i": {"type": "integer"}, "kind": {"type": "string", "enum": list(TRIVIA_KINDS)}},
            "required": ["i", "kind"], "additionalProperties": False}}},
        "required": ["kinds"], "additionalProperties": False,
    }
    resp = client.beta.messages.create(
        model=MODEL,
        max_tokens=16000,
        messages=[{"role": "user", "content":
                   "Sort each film trivia below into exactly one kind. When several fit, "
                   "pick the first that fits in this order:\n" + kinds +
                   "\n\nTrivia:\n" + listing}],
        output_config={"effort": "low", "format": {"type": "json_schema", "schema": schema}},
        betas=["server-side-fallback-2026-07-01"],
        fallbacks="default",
    )
    if resp.stop_reason in ("refusal", "max_tokens"):
        log.warning("trivia classification stopped: %s", resp.stop_reason)
        return
    text = next((b.text for b in reversed(resp.content) if b.type == "text"), "")
    for row in json.loads(text).get("kinds", []):
        if 0 <= row["i"] < len(items):
            items[row["i"]]["kind"] = row["kind"]


def trivia_score(it: dict, cfg: Config) -> float:
    """IMDb interest weighted by what the trivia is about; many links scores low."""
    # Votes ** 0.6: more votes still count, but content boosts can catch up
    # (1.0 = votes count fully, 0.5 = square root).
    score = it["interested"] ** cfg.trivia_vote_weight
    if it["voted"]:
        score *= it["interested"] / it["voted"]
    score *= cfg.trivia_kind_boosts.get(it.get("kind") or "production", 1.0)
    if it.get("links", 0) > cfg.trivia_max_links:
        score *= 0.1
    return score


def prominent_people(items: list[dict], names: list[str], cfg: Config) -> list[str]:
    """People who come up again and again in the trivia (e.g. the composer on
    Dune). Their story is part of the film's story, so one trivia about them
    gets a boost even if it is behind the scenes."""
    if not items:
        return []
    counts = {n: sum(1 for it in items if mentions(it["text"], n)) for n in set(names)}
    need = max(cfg.trivia_prominent_min, cfg.trivia_prominent_share * len(items))
    ranked = sorted((c, n) for n, c in counts.items() if c >= need)
    return [n for _, n in reversed(ranked)][:3]


def select_trivia(items: list[dict], cfg: Config, directors: list[str] = (),
                  cast: list[str] = (), crew: list[str] = ()) -> list[dict]:
    """Code-side selection rules. Claude picks the final <=3 from these.

    - no spoilers
    - items whose first sentence names the director are flagged; Claude
      decides whether their topic is allowed (see brief.md)
    - cast names shortened to surnames, then at most trivia_max_source_words
    - sorted by IMDb interest; more than trivia_max_links links scores low
    """
    prominent = [p for p in prominent_people(items, list(cast) + list(crew), cfg)
                 if p not in directors]
    out = []
    for it in items:
        if it["spoiler"]:
            continue
        about_director = any(mentions(first_sentence(it["text"]), d) for d in directors)
        # A director who also acts: Claude decides if it's about the acting role
        director_acts = about_director and any(d in cast for d in directors)
        text = shorten_cast_names(it["text"], list(cast))
        if word_count(text) > cfg.trivia_max_source_words:
            continue
        score = trivia_score(it, cfg)
        about = [p for p in prominent if mentions(first_sentence(it["text"]), p)]
        if about:
            score *= cfg.trivia_prominent_boost
        out.append({**it, "text": text, "score": score, "kind": it.get("kind"),
                    "about_director": about_director, "director_also_acts": director_acts,
                    "prominent_person": about[0] if about else None})
    out.sort(key=lambda it: it["score"], reverse=True)
    return out[: cfg.trivia_candidates]


def check_final_trivia(trivia: list[str], cfg: Config) -> list[str]:
    """Enforce the hard rules on Claude's rewritten trivia."""
    ok = [t.strip() for t in trivia if t.strip() and word_count(t) <= cfg.trivia_max_words]
    return ok[:3]


# --------------------------------------------------------------------------
# Wikidata awards
# --------------------------------------------------------------------------

AWARDS_QUERY = """
SELECT ?kind ?awardLabel ?forLabel ?year WHERE {
  ?work wdt:P345 "%s" .
  { ?work p:P166 ?st . ?st ps:P166 ?award . BIND("won" AS ?kind) }
  UNION
  { ?work p:P1411 ?st . ?st ps:P1411 ?award . BIND("nominated" AS ?kind) }
  OPTIONAL { ?st pq:P585 ?date . BIND(YEAR(?date) AS ?year) }
  OPTIONAL { ?st pq:P1686 ?for . }
  SERVICE wikibase:label { bd:serviceParam wikibase:language "en". }
}
"""


def wikidata_awards(imdb_id: str) -> list[dict]:
    url = "https://query.wikidata.org/sparql?" + urllib.parse.urlencode(
        {"query": AWARDS_QUERY % imdb_id, "format": "json"})
    data = json.loads(http_get(url, {"User-Agent": UA_SCRIPT, "Accept": "application/sparql-results+json"}))
    out = []
    for b in data["results"]["bindings"]:
        row = {"result": b["kind"]["value"], "award": b["awardLabel"]["value"]}
        if "forLabel" in b:
            row["for"] = b["forLabel"]["value"]
        if "year" in b:
            row["year"] = b["year"]["value"]
        out.append(row)
    return out


# --------------------------------------------------------------------------
# Claude
# --------------------------------------------------------------------------

OUTPUT_SCHEMA = {
    "type": "object",
    "properties": {
        "skip": {"type": "string", "enum": ["", "negative", "unknown"],
                 "description": "Empty string unless the title should be skipped."},
        "label": {"type": "string", "enum": ["", "reappraised", "cult favourite", "ended early"]},
        "consensus": {"type": "string"},
        "mood": {"type": "string"},
        "headsup": {"type": "string", "description": "Empty string when not needed."},
        "trivia": {"type": "array", "items": {"type": "string"}},
        "awards": {"type": "string", "description": "Empty string when nothing notable."},
    },
    "required": ["skip", "label", "consensus", "mood", "headsup", "trivia", "awards"],
    "additionalProperties": False,
}


def generate(client: anthropic.Anthropic, cfg: Config, item: dict, trivia: list[dict],
             awards: list[dict] | None) -> dict:
    kind = "series" if item["Type"] == "Series" else "film"
    facts = {
        "type": kind,
        "title": item.get("Name"),
        "year": item.get("ProductionYear"),
        "genres": item.get("Genres", []),
        "overview": item.get("Overview", ""),
        "ids": item.get("ProviderIds", {}),
        "director": people(item, "Director"),
        "cast": people(item, "Actor")[:15],
        "imdb_trivia_candidates": [
            {"text": t["text"], "words": word_count(t["text"]),
             "needs_shortening": word_count(t["text"]) > cfg.trivia_max_words,
             "about_director": t.get("about_director", False),
             "director_also_acts": t.get("director_also_acts", False),
             "prominent_person": t.get("prominent_person")}
            for t in trivia],
        "wikidata_awards": awards if awards is not None else "not available",
    }
    prompt = (
        f"Write the detail-page texts for this {kind}. Use web search to check how critics "
        "received it unless you know it well. Reply with the JSON object only.\n\n"
        + json.dumps(facts, ensure_ascii=False, indent=2)
    )
    messages = [{"role": "user", "content": prompt}]
    system = (HERE / "brief.md").read_text(encoding="utf-8")

    for _ in range(5):  # resume on pause_turn (long web-search turns)
        resp = client.beta.messages.create(
            model=MODEL,
            max_tokens=16000,
            system=system,
            messages=messages,
            tools=[{"type": "web_search_20260209", "name": "web_search", "max_uses": 5}],
            output_config={
                "effort": cfg.effort,
                "format": {"type": "json_schema", "schema": OUTPUT_SCHEMA},
            },
            betas=["server-side-fallback-2026-07-01"],
            fallbacks="default",
        )
        if resp.stop_reason == "pause_turn":
            messages.append({"role": "assistant", "content": resp.content})
            continue
        break
    else:
        raise RuntimeError("model kept pausing")

    if resp.stop_reason == "refusal":
        raise RuntimeError(f"refused: {getattr(resp.stop_details, 'category', None)}")
    if resp.stop_reason == "max_tokens":
        raise RuntimeError("hit max_tokens")
    texts = [b.text for b in resp.content if b.type == "text"]
    if not texts:
        raise RuntimeError("no text in response")
    data = json.loads(texts[-1])
    data["trivia"] = check_final_trivia(data.get("trivia", []), cfg)
    data["model"] = resp.model
    for key in ("skip", "label", "headsup", "awards"):
        data[key] = data.get(key) or None
    return data


# --------------------------------------------------------------------------
# Output for the app
# --------------------------------------------------------------------------

def write_json(cfg: Config, item: dict, data: dict) -> Path | None:
    tmdb = (item.get("ProviderIds") or {}).get("Tmdb")
    if not tmdb:
        return None
    sub = "tv" if item["Type"] == "Series" else "movie"
    path = cfg.out_dir / sub / f"{tmdb}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    doc = {
        "version": FORMAT_VERSION,
        "tmdb": tmdb,
        "imdb": (item.get("ProviderIds") or {}).get("Imdb"),
        "type": "series" if sub == "tv" else "movie",
        "title": item.get("Name"),
        "year": item.get("ProductionYear"),
        "generated": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        **{k: data.get(k) for k in ("skip", "label", "consensus", "mood", "headsup", "trivia", "awards")},
    }
    tmp = path.with_suffix(".tmp")
    tmp.write_text(json.dumps(doc, ensure_ascii=False, indent=2), encoding="utf-8")
    os.replace(tmp, path)
    return path


def block_to_data(block: ET.Element) -> dict:
    """Rebuild the snippet data from an existing nfo block (for --export)."""
    data = {"skip": block.get("skip")}
    for key in ("label", "consensus", "mood", "headsup", "awards"):
        el = block.find(key)
        data[key] = el.text if el is not None else None
    data["trivia"] = [i.text for i in block.findall("trivia/item") if i.text]
    return data


# --------------------------------------------------------------------------
# Main
# --------------------------------------------------------------------------

def process(client, cfg: Config, item: dict, args) -> str:
    name = f'{item.get("Name")} ({item.get("ProductionYear")})'
    nfo = nfo_path(cfg, item)
    block = existing_block(nfo) if nfo else None

    if args.export:
        if block is not None:
            write_json(cfg, item, block_to_data(block))
            return "exported"
        return "nothing"

    if not args.force and not needs_work(block, cfg):
        return "done"
    if nfo is None:
        log.warning("%s: no .nfo found next to %s; writing JSON only", name, item.get("Path"))

    ids = item.get("ProviderIds") or {}
    imdb = ids.get("Imdb")
    trivia, awards = [], None
    if imdb:
        try:
            crew = [p for k in ("Composer", "Writer", "Producer") for p in people(item, k)]
            raw = imdb_trivia(imdb)
            try:
                classify_trivia(client, raw)
            except anthropic.APIError as e:
                log.warning("%s: trivia classification failed, ranking on votes only: %s", name, e)
            trivia = select_trivia(raw, cfg, people(item, "Director"),
                                   people(item, "Actor"), crew)
        except (urllib.error.URLError, json.JSONDecodeError, TimeoutError) as e:
            log.warning("%s: IMDb trivia failed: %s", name, e)
        try:
            awards = wikidata_awards(imdb)
        except (urllib.error.URLError, json.JSONDecodeError, KeyError, TimeoutError) as e:
            log.warning("%s: Wikidata failed: %s", name, e)
    else:
        log.info("%s: no IMDb id, skipping trivia and Wikidata", name)

    data = generate(client, cfg, item, trivia, awards)

    if args.dry_run:
        print(json.dumps({"title": name, **data}, ensure_ascii=False, indent=2))
        return "dry-run"
    if nfo:
        write_nfo_block(nfo, data)
    write_json(cfg, item, data)
    return f"skip:{data['skip']}" if data.get("skip") else "written"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--limit", type=int, default=20, help="max titles to generate per run (default 20)")
    ap.add_argument("--item", help="only this Jellyfin item id")
    ap.add_argument("--force", action="store_true", help="regenerate even if the nfo already has texts")
    ap.add_argument("--dry-run", action="store_true", help="print the result, write nothing")
    ap.add_argument("--export", action="store_true",
                    help="rebuild the JSON files from existing nfo blocks, no API calls")
    ap.add_argument("--test-trivia", metavar="IMDB_ID",
                    help="only fetch and rank IMDb trivia for this id and print it (no Jellyfin, no API)")
    ap.add_argument("--trivia-file", metavar="PATH",
                    help="like --test-trivia, but read trivia copied from the IMDb trivia page")
    ap.add_argument("--classify", action="store_true",
                    help="with --test-trivia/--trivia-file: let Claude sort the trivia by kind first")
    ap.add_argument("--director", action="append", default=[], help="with --test-trivia")
    ap.add_argument("--cast", default="", help="with --test-trivia: comma-separated names")
    ap.add_argument("--crew", default="", help="with --test-trivia: comma-separated names (composer etc.)")
    ap.add_argument("-v", "--verbose", action="store_true")
    args = ap.parse_args()
    logging.basicConfig(level=logging.DEBUG if args.verbose else logging.INFO,
                        format="%(asctime)s %(levelname)s %(message)s")

    cfg = Config()
    if args.test_trivia or args.trivia_file:
        if args.trivia_file:
            raw = parse_pasted_trivia(Path(args.trivia_file).read_text(encoding="utf-8"))
        else:
            raw = imdb_trivia(args.test_trivia)
        if args.classify:
            classify_trivia(anthropic.Anthropic(), raw)
        cast = [c.strip() for c in args.cast.split(",") if c.strip()]
        crew = [c.strip() for c in args.crew.split(",") if c.strip()]
        picked = select_trivia(raw, cfg, args.director, cast, crew)
        print(json.dumps({"fetched": len(raw), "candidates": picked, "all": raw},
                         ensure_ascii=False, indent=2))
        return 0
    if not cfg.jellyfin_key:
        log.error("JELLYFIN_API_KEY is not set")
        return 2
    client = None if args.export else anthropic.Anthropic()

    items = jellyfin_items(cfg, args.item)
    generated = 0
    for item in items:
        if not args.export and generated >= args.limit:
            log.info("limit of %d reached; the rest is picked up next run", args.limit)
            break
        name = f'{item.get("Name")} ({item.get("ProductionYear")})'
        try:
            result = process(client, cfg, item, args)
        except anthropic.RateLimitError:
            log.error("rate limited; stopping this run")
            break
        except anthropic.APIStatusError as e:
            log.error("%s: API error %s: %s", name, e.status_code, e.message)
            continue
        except anthropic.APIConnectionError as e:
            log.error("network error talking to the API: %s; stopping this run", e)
            break
        except Exception as e:  # keep going with the next title
            log.exception("%s: failed: %s", name, e)
            continue
        if result not in ("done", "nothing"):
            log.info("%s: %s", name, result)
        if result in ("written", "dry-run") or result.startswith("skip:"):
            generated += 1
            time.sleep(1)
    return 0


if __name__ == "__main__":
    sys.exit(main())
