# Review snippets

Generates short detail-page texts for new films and series in Jellyfin:
critics' consensus, mood, an optional heads-up, up to 3 trivia snippets and an
awards summary. The writing rules are in [brief.md](brief.md).

## How it works

Each run asks Jellyfin for all movies and series (newest first) and handles
every title whose `.nfo` has no `<wholphinfluid>` block yet:

1. **Trivia candidates** come from the title's IMDb trivia page (the approach
   of [gamontal/imdb-trivia](https://github.com/gamontal/imdb-trivia), updated
   for the current site). Claude first sorts each trivia by kind (hidden
   detail, theme, on screen, craft, production, franchise, off screen); the
   ranking is votes ** 0.6 times a boost per kind (`SNIPPETS_TRIVIA_KIND_BOOSTS`). Claude picks
   at most 3 and rewrites them in its own words. Rules: `select_trivia()` in
   `snippets.py` and the *Trivia* section of `brief.md`.
2. **Awards** come from Wikidata (wins and nominations, looked up by IMDb id).
3. **Claude** (`claude-opus-5-5`, web search on) writes the texts as JSON,
   following `brief.md`.
4. The result is written to:
   - the `.nfo` as a `<wholphinfluid>` block. This is the source of truth.
     Jellyfin copies elements it doesn't know back when it rewrites an nfo
     (`AddCustomTags` in `BaseNfoSaver`), so the block survives metadata
     refreshes without any locking. Jellyfin doesn't expose it in its API,
     which is why there is also:
   - `<SNIPPETS_OUT_DIR>/movie/<tmdb>.json` or `.../tv/<tmdb>.json`, which the
     app reads over HTTP.

Titles with mostly negative reviews get `skip="negative"` and are never retried.
Titles with too little coverage get `skip="unknown"` and are retried after 30
days. Titles without an `.nfo` get only the JSON file and a warning in the log.

```xml
<movie>
  ...
  <wholphinfluid version="1" generated="2026-12-03T19:12:34Z" model="claude-opus-5-5">
    <consensus>Villeneuve finishes what Part One started, ...</consensus>
    <mood>Tense and gripping. Big screen, loud sound, full attention.</mood>
    <awards>Won two Oscars, ...</awards>
    <trivia>
      <item>Austin Butler shaved off his eyebrows ...</item>
    </trivia>
  </wholphinfluid>
</movie>
```

## Setup (Linux server running Jellyfin)

```sh
sudo mkdir -p /opt/wholphinfluid-snippets /srv/wholphinfluid-snippets
sudo cp -r snippets.py brief.md requirements.txt snippets.env.example systemd /opt/wholphinfluid-snippets/
cd /opt/wholphinfluid-snippets
sudo python3 -m venv venv && sudo venv/bin/pip install -r requirements.txt
sudo cp snippets.env.example snippets.env && sudo nano snippets.env
sudo chown -R jellyfin: /opt/wholphinfluid-snippets /srv/wholphinfluid-snippets
sudo chmod 600 snippets.env
```

- `JELLYFIN_API_KEY`: Dashboard → API Keys → +.
- `ANTHROPIC_API_KEY`: from the Claude Console (or run `ant auth login` as the
  user that runs the script).
- The script must be able to write the `.nfo` files, so run it as the same user
  as Jellyfin. If Jellyfin runs in Docker and sees the media under another path,
  set `SNIPPETS_PATH_MAP`, e.g. `/media=/mnt/storage/media`.

Try one title first, without writing anything:

```sh
set -a; . ./snippets.env; set +a
venv/bin/python snippets.py --item <jellyfin item id> --dry-run
```

Then let a timer pick up new titles every 30 minutes, and serve the JSON:

```sh
sudo cp systemd/* /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now wholphinfluid-snippets.timer wholphinfluid-snippets-http.service
journalctl -u wholphinfluid-snippets -f
```

The JSON is then at `http://<server>:8097/movie/<tmdb>.json`.

## Options

| Flag | |
|---|---|
| `--limit N` | Max titles generated per run (default 20). The first run over an existing library works through it 20 at a time. |
| `--item ID` | Only this Jellyfin item. |
| `--force` | Regenerate even if the nfo already has a block. |
| `--dry-run` | Print the result instead of writing. |
| `--export` | Rebuild all JSON files from the nfo blocks. No API calls. |
| `--trivia-file PATH` | Rank trivia copied from an IMDb trivia page (text with "Helpful / up / down" after each item). Add `--classify` to let Claude sort them by kind first, and `--director`, `--cast`, `--crew` for the name rules. |

## Costs

Every new title is one Claude request with up to 5 web searches. Use
`--limit` to cap a run.
