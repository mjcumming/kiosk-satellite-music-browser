#!/usr/bin/env python3
"""Write assets/cards/browser.json and music.json. Built from Python because tiles and rows repeat."""
import json
from pathlib import Path
from queue_card import queue_card
from rooms_card import rooms_card
from playlist_card import playlist_card
from sound_card import sound_card

LINK = "ks://plugin/music-browser/"
CLEAR = "rgba(0,0,0,0)"
GLASS, RIM = "rgba(150,185,255,0.10)", "rgba(190,215,255,0.22)"


# Nothing in a template can ask how wide its card is, but a texture is told. This one is a pixel high and empty, and the
# plugin publishes its width as `data.size`. Until it has, the page goes by the screen, less a usual rail and margins.
def ruler(name):
    return {"type": "texture", "renderer": "ruler", "height": 1, "args": {"card": name}}


def room_for(name):
    return f"=data.size.{name} ?? (data.lib.width ?? 961) - 136"


def link(expression, **extra):
    return {"action": "navigate", "navigation_path": f"='{LINK}' + {expression}", **extra}


def text(value, size, **extra):
    return {"type": "text", "text": value, "size": size, "max_lines": 1, **extra}


def box(child=None, **extra):
    return {"type": "box", **extra, **({"child": child} if child else {})}


PLAY = link("'play/' + encode(puri) + '/' + encode(pname) + '/' + encode(config.home ?? '-') + '/' + encode(data.room.target ?? '-')")
OPTIONS = link("'details/open/' + encode(puri)")
STATE = {"st": "=ui.uri == puri && (ui.state == 'starting' || ui.state == 'playing' || ui.state == 'failed') ? ui.state : ''"}
ITEM = {"puri": "=p.uri", "pname": "=p.name", "psub": "=p.sub", "pimg": "=p.img", "picon": "=p.icon"}
STATE_ICON = "=st == 'playing' ? 'mdi:equalizer' : st == 'failed' ? 'mdi:alert-circle-outline' : 'mdi:progress-clock'"


def status(idle, width, align):
    """The line under a name: who it is by, or what a tap is doing."""
    return box(
        text("=st == 'starting' ? 'Starting…' : st == 'playing' ? 'Playing' : st == 'failed' ? 'Didn’t start' : " + idle,
             14, weight="=st == '' ? 'medium' : 'bold'",
             color="=st == 'starting' ? skin.background : st == 'playing' ? skin.fill : st == 'failed' ? '#FFB74D' : skin.muted"),
        height=22, width=width, radius=11, align=align,
        fill=f"=st == 'starting' ? skin.primary : '{CLEAR}'")


def picture(size, radius, icon_size):
    src = "='' + data.lib.base + '/imageproxy/' + pimg + '?size=256&fmt=jpg'"
    return [
        box({"type": "icon", "icon": "=picon", "size": f"={size} * 0.4", "color": "skin.muted"},
            radius=radius, fill="skin.card", align="center", visible="=pimg == ''"),
        {"type": "image", "src": src, "width": f"={size}", "height": f"={size}", "fit": "cover", "radius": radius, "visible": "=pimg != ''"},
        box({"type": "column", "gap": 6, "children": [
                {"type": "icon", "size": icon_size, "color": "skin.text", "icon": STATE_ICON, "visible": "=st != 'failed' || w >= 140 || style == 'flat'"},
                {"type": "text", "visible": "=st == 'failed' && style != 'flat'", "text": "=ui.why ?? ''", "size": "=w < 140 ? 12 : 13", "max_lines": "=w < 140 ? 6 : 4", "align": "center"}]},
            radius=radius, visible="=st != ''", align="center", padding=4,
            fill="=st == 'failed' ? 'rgba(8,16,31,0.85)' : 'rgba(8,16,31,0.6)'")]


# A cover with its name under it. Artists are round.
cover = box({"type": "column", "align": "=style == 'round' ? 'center' : 'start'", "gap": 2, "children": [
    {"type": "stack", "width": "=w", "height": "=w", "children": picture("w", "=style == 'round' ? w / 2 : 14", "=st == 'failed' ? 32 : 52")},
    {"type": "spacer", "size": 4},
    text("=pname", 16, weight="bold"),
    status("psub", "=w", "=st == '' && style != 'round' ? 'left' : 'center'")]},
    width="=w", let={**ITEM, **STATE}, tap=PLAY)

# A short wide tile, for genres, stations and search results.
flat = box({"type": "row", "gap": 12, "children": [
    {"type": "stack", "width": 48, "height": 48, "children": picture("48", 10, 28)},
    {"type": "column", "align": "start", "gap": 2, "children": [
        box(text("=pname", 16, weight="bold"), width="=fw - 86", align="left"),
        {**status("psub", "=fw - 86", "=st == '' ? 'left' : 'center'"), "visible": "=st != 'failed'"},
        # No room for the reason on the small picture, so it takes the line under the name, and one more.
        box({"type": "text", "text": "='Didn’t start: ' + (ui.why ?? '')", "size": 13, "weight": "medium", "max_lines": 2, "color": "#FFB74D"},
            width="=fw - 86", align="left", visible="=st == 'failed'"),
        ]}]},
    width="=fw", height=68, radius=14, padding=[6, 10, 6, 10], fill=GLASS, border=RIM,
    border_width=1, align="left", let={**ITEM, **STATE}, tap=PLAY)


def below(space, child, **extra):
    """`child` with room above it. A hidden block keeps its gap in releases up to 2026.12.21, so gaps are margins here."""
    return box(child, margin=[space, 0, 0, 0], **extra)


def rows(items, across, tile):
    """A repeat draws up to 50 rows. Up to three blocks cover 240 tiles at two per row."""
    return {"type": "repeat", "as": "block", "gap": 14,
            "items": f"=filter(slice(steps, 0, 3), i => i * 50 * {across} < len({items}))",
            "template": {"type": "repeat", "as": "r", "gap": 14,
                         "items": f"=filter(slice(steps, block * 50, (block + 1) * 50), i => i * {across} < len({items}))",
                         "template": {"type": "repeat", "direction": "row", "gap": "=gap", "as": "p",
                                      "items": f"=slice({items}, r * {across}, (r + 1) * {across})", "template": tile}}}


def section(title, body, **extra):
    return {"type": "column", "align": "start", "gap": 10, "children": [text(title, 20, weight="bold"), *body], **extra}


def pill(label, on, tap, width=None, height=40, size=17):
    return box(text(label, size, weight="bold", color=f"={on} ? skin.background : skin.text"),
               height=height, radius=height // 2, padding=[0, 18, 0, 18] if width is None else 0, align="center",
               fill=f"={on} ? skin.text : '{GLASS}'", border=RIM, border_width=1, tap=tap, **({"width": width} if width else {}))


SEARCH = link("'search/' + encode(value)", input={"type": "text", "title": "Search Music Assistant", "placeholder": "Song, artist, album, playlist, station, podcast or audiobook", "max_length": 100})


def tab_rows(options, selected, tap, count):
    """Wrap the tabs and search filters at the width of the card."""
    button = pill("=opt.label", selected, tap, width="=tw", size="=tw < 106 ? 14 : 16")
    return {"type": "repeat", "gap": 6, "as": "line", "items": "=filter(slice(steps, 0, 5), i => i * across < len(choices))",
            "let": {"choices": options, "across": count, "tw": "=floor((full + 6) / across) - 6"},
            "template": {"type": "repeat", "direction": "row", "gap": 6, "as": "opt",
                         "items": "=slice(choices, line * across, (line + 1) * across)", "template": button}}


def browse_link(action):
    return link("'tab/' + b.category + '/' + " + action + " + '/' + b.key")


tabs = tab_rows("=lib.tabs ?? []", "lib.tab == opt.key", link("'tab/' + opt.key"), "=navCols")
filters = tab_rows("=b.options ?? []", "b.filter == opt.key", browse_link("opt.key"),
                   "=b.category == 'search' ? (full >= 794 ? 8 : full >= 394 ? 4 : 2) : full < 298 ? 2 : 3")
pager = box({"type": "row", "gap": 6, "children": [
    box({**pill("Previous", "false", browse_link("'older'"), width="=pagerWidth", size=14), "visible": "=b.older"}, width="=pagerWidth"),
    text("='' + b.page", 15, weight="bold"),
    box({**pill("Next", "false", browse_link("'newer'"), width="=pagerWidth", size=14), "visible": "=b.newer"}, width="=pagerWidth")]},
    let={"pagerWidth": "=min(104, floor((full - 58) / 2))"}, width="=full", align="center", margin=[12, 0, 0, 0],
    visible="=b.older || b.newer")


def explore_link(action):
    suffix = " + '/' + folder.index" if action == "folder" else ""
    return link(f"'tab/' + ex.category + '/{action}/' + ex.key" + suffix)


explore_header = box({"type": "row", "align": "center", "gap": 6, "fill": True, "children": [
    {**pill("Back", "false", explore_link("back"), width=60, size=14), "visible": "=ex.back"},
    text("=ex.title", 18, weight="bold", max_lines=2, flex=1),
    box({"type": "icon", "icon": "mdi:refresh", "color": "skin.text", "size": 24},
        width=42, height=42, radius=21, align="center", fill="skin.card", tap=explore_link("refresh"), visible="=!ex.loading")]},
    width="=full", margin=[12, 0, 0, 0], visible="=ex != null")
folders = {"type": "repeat", "as": "folder", "items": "=items", "gap": 6, "template":
           box({"type": "row", "align": "center", "gap": 10, "fill": True, "children": [
               text("♫", 24, color="skin.primary"),
               {"type": "column", "flex": 1, "align": "start", "children": [
                   text("=folder.name", 17, max_lines=2, weight="bold"),
                   text("=folder.sub", 14, color="skin.muted", visible="=(folder.sub ?? '') != ''")]},
               {"type": "icon", "icon": "mdi:chevron-right", "color": "skin.text", "size": 22}]},
               width="=full", radius=14, padding=12, fill="skin.card", tap=explore_link("folder"))}

def queue_button(view):
    return pill("Queue", "false", link(f"'queue/open/{view}'"), width="=full < 300 ? 62 : 82", height=36, size=15)


def transport(command, icon):
    return box({"type": "icon", "icon": icon, "size": 24, "color": "skin.text"},
               width=40, height=40, align="center", tap=link(f"'{command}'"))


browser_player = box({"type": "row", "fill": True, "gap": 4, "children": [
    box({"type": "column", "align": "start", "children": [
        text("=(data.room.name ?? '') == '' ? 'No speaker' : data.room.group ? 'Group · ' + data.room.name : data.room.name", 15, weight="bold"),
        text("=data.room.title ?? 'Tap a cover to play'", 14, color="skin.muted")]},
        flex=1, height=42, align="left", tap={"action": "navigate", "navigation_path": "=config.home ?? ''"}),
    {**transport("previous", "mdi:skip-previous"), "visible": "=full >= 360"},
    transport("playPause", "=data.room.playing ? 'mdi:pause' : 'mdi:play'"),
    {**transport("next", "mdi:skip-next"), "visible": "=full >= 360"},
    box({"type": "row", "gap": 4, "children": [
        {"type": "icon", "icon": "mdi:magnify", "size": 22, "color": "skin.text"},
        {**text("Search", 15, weight="bold"), "visible": "=full >= 480"}]},
        width="=full >= 480 ? 94 : 40", height=40, radius=20, align="center", fill=GLASS, tap=SEARCH),
    queue_button("browser")]}, width="=full", margin=[0, 0, 10, 0])

# "Name | subtitle | playlist" as the Music page's genre buttons hold it.
OWN = ("map(filter(config.genres ?? [], e => contains(state(e.entity ?? e) ?? '', ' | ')), e => state(e.entity ?? e))")
own_tile = json.loads(json.dumps(flat))
own_tile["let"] = {
    "a": "=find(steps, i => slice(raw, i, i + 3) == ' | ')",
    "rest": "=slice(raw, a + 3)",
    "b": "=find(steps, i => slice(rest, i, i + 3) == ' | ')",
    "plist": "=b == null ? rest : slice(rest, b + 3)",
    "puri": "='find:' + plist", "pname": "=slice(raw, 0, a)", "psub": "=plist", "pimg": "=''", "picon": "='mdi:music-circle'",
    **STATE}
own_rows = rows("own", "fc", own_tile)
own_rows["template"]["template"]["as"] = "raw"

# The cover still plays on a single tap. A separate target opens options without starting a song.
# Some Kiosk Satellite builds draw a hollow circle for every unsupported icon.
options = box(text("•••", 16, weight="bold", color="skin.text"),
              height=38, width=38, radius=19, fill="skin.card", align="center", tap=OPTIONS)
cover["hold"] = flat["hold"] = OPTIONS
cover["child"]["children"][0]["children"].append({**options, "position": {"right": 4, "top": 4}, "visible": "=st == ''"})
flat["child"]["children"][1]["flex"] = 1
for line in flat["child"]["children"][1]["children"]:
    line["width"] = "=fw - 130"
flat["child"]["children"].append(options)


def detail_button(action, label, active="false", **extra):
    tap = link(f"'choose/{action}/' + d.key + '/' + choice.index + '/' + encode(config.home ?? '-')")
    if action == "preview":
        tap = link("'choose/' + (listening ? 'stop' : 'preview') + '/' + d.key + '/' + choice.index + (ui.dj ? '/dj' : '/kiosk')")
    return {**pill(label, active, tap, width="=buttonWidth", height=40, size="=full < 280 ? 12 : 14"), **extra}


def choice_row(item):
    buttons = {"type": "row", "gap": 4, "children": [
        detail_button("preview", "=listening ? 'Stop' : 'Preview'", "listening", visible="=choice.track"),
        detail_button("play", "Play"),
        detail_button("next", "=full < 320 ? 'Next' : 'Play next'"),
        detail_button("add", "Add")]}
    if item == "=song":
        buttons["children"].insert(0, {**pill("Open", "false", link("'details/openAlbum/' + d.key + '/' + choice.index"),
                                              width="=buttonWidth", size=14), "visible": "=d.albums == true"})
    title = {"type": "column", "align": "start", "children": [
        text("=choice.name", 17, weight="bold", max_lines=2),
        text("=listening ? (sample == 'playing' ? (ui.dj ? 'DJ Preview · Bluetooth' : 'Preview on this kiosk') : sample == 'selecting' ? 'Choose your headphones…' : 'Loading preview…') : sample == 'headset' ? 'Stopped · Check Bluetooth headphones' : sample == 'failed' ? 'Preview unavailable' : action == 'failed' ? ui.why : action == 'starting' ? 'Starting…' : action == 'playing' ? 'Playing' : action == 'adding' ? 'Adding…' : action == 'added' ? 'Added to queue' : action == 'next' ? 'Queued next' : choice.sub",
             14, color="=listening || action != '' ? skin.primary : skin.muted", max_lines=2)]}
    edit = box(text("=choice.track ? 'Save' : 'Edit'", 14, weight="bold", color="skin.primary"),
               width=62, height=42, radius=21, align="center", fill=GLASS, visible="=choice.track || choice.playlist",
               tap=link("'choose/playlist/' + d.key + '/' + choice.index + '/-'"))
    # A two-line layout for narrower panels keeps every action outside the title's tap area.
    return box({"type": "column", "align": "start", "children": [
        {"type": "row", "gap": 8, "fill": True, "children": [
            {**title, "flex": 1}, edit, {**buttons, "visible": "=full >= 640"}]},
        below(6, buttons, visible="=full < 640")]},
        width="=full", padding=8, radius=14, fill="skin.card",
        let={"choice": item, "sample": "=choice.uri == ui.preview ? ui.previewStatus : ''",
             "action": "=choice.uri == ui.uri ? ui.state : ''",
             "listening": "=sample == 'selecting' || sample == 'loading' || sample == 'playing'",
             "buttonWidth": "=min(90, floor((full - 28) / 4))"})


def detail_link(action):
    return link(f"'details/{action}/' + d.key")


details = {"type": "column", "align": "start", "gap": 8, "visible": "=lib.detail != null",
           "let": {"d": "=lib.detail", "samples": "=d.main.track || (len(d.items ?? []) > 0 && d.items[0].track)"},
           "children": [
               box({"type": "row", "fill": True, "gap": 8, "children": [
                   pill("Back", "false", detail_link("back"), width=72, size=15),
                   text("='Queue · ' + d.target", 15, flex=1, weight="bold"),
                   box(text("=d.favorite ? '♥' : '♡'", 26, color="=d.favorite ? skin.primary : skin.text"),
                       width=44, height=44, radius=22, align="center",
                       fill="skin.card", tap=detail_link("favorite"), visible="=d.favorite != null")]}, width="=full"),
               text("=d.favoriteNote ?? ''", 15, color="skin.muted", max_lines=3, visible="=d.favoriteNote != null"),
               {"type": "row", "align": "center", "gap": 6, "visible": "=samples", "children": [
                   text("Preview output", 15, weight="bold", visible="=full >= 370"),
                   pill("Kiosk", "!ui.dj", link("'choose/output/' + d.key + '/kiosk/-'"), width=76, size=14),
                   pill("DJ Preview", "ui.dj", link("'choose/output/' + d.key + '/dj/-'"), width=112, size=14),
                   text("Bluetooth only", 14, color="skin.muted", visible="=ui.dj && full >= 510")]},
               text("=ui.outputNote", 14, color="skin.muted", max_lines=3, visible="=samples && (ui.outputNote ?? '') != ''"),
               choice_row("=d.main"),
               {"type": "row", "gap": 8, "visible": "=d.artist == true", "children": [
                   pill("Tracks", "!d.albums", detail_link("tracks"), width=100, size=15),
                   pill("Albums", "d.albums", detail_link("albums"), width=100, size=15)]},
               box({"type": "row", "fill": True, "gap": 8, "children": [
                   text("='Preview · ' + (ui.previewLevel ?? 100) + '%'", 14, weight="bold"),
                   box({"type": "slider", "min": 0, "max": 100, "step": 1, "height": 34, "radius": 12,
                        "value": "=ui.previewLevel ?? 100", "color": "skin.primary", "track": "skin.border",
                        "on_change": link("'choose/level/' + d.key + '/' + round(value) + '/-'")}, flex=1, height=40, align="center")]},
                   width="=min(full, 440)", visible="=samples"),
               text("=d.note ?? ''", 16, color="skin.muted", max_lines=3, visible="=d.note != null"),
               {"type": "repeat", "gap": 6, "items": "=d.items ?? []", "as": "song", "template": choice_row("=song")},
               {"type": "row", "gap": 6, "visible": "=d.older || d.newer", "children": [
                   {**pill("Previous", "false", detail_link("older"), width=100, size=15), "visible": "=d.older"},
                   {**pill("Next", "false", detail_link("newer"), width=100, size=15), "visible": "=d.newer"}]}]}

card = {
    "type": "column", "shell": False, "align": "start",
    "let": {
        "lib": "=data.lib", "ui": "=data.ui", "steps": "=data.lib.steps ?? []",
        "full": room_for("browser"), "gap": "=14",
        # Covers stay big enough to tap on a phone or a portrait screen.
        "cols": "=min(config.columns ?? (full < 440 ? 3 : full < 700 ? 4 : full < 1000 ? 5 : 6), max(2, floor((full + gap) / (64 + gap))))",
        "navCols": "=full >= 994 ? 10 : full >= 494 ? 5 : full >= 294 ? 3 : 2",
        "ex": "=lib.explore", "b": "=lib.browse ?? lib.explore",
        "w": "=floor((full - gap * (cols - 1)) / cols)",
        # The picture, options button, padding and gaps take 130. Keep 96 for the title.
        "fc": "=min(clamp(round(cols * 0.6), 2, 4), max(1, floor((full + gap) / (226 + gap))))",
        "fw": "=floor((full - gap * (fc - 1)) / fc)",
        "own": "=" + OWN,
    },
    "children": [
        ruler("browser"),
        tabs,
        explore_header,
        below(12, {"type": "column", "align": "start", "gap": 8, "children": [
            text("=lib.tab == 'search' ? 'Search · ' + lib.query : 'Show'", 16, weight="bold", max_lines=2),
            filters]}, visible="=lib.browse != null"),
        pager,
        below(18, {"type": "column", "align": "start", "gap": 10, "children": [text("Genres", 20, weight="bold"), own_rows]},
              visible="=lib.tab == 'radio' && len(own) > 0", let={"style": "='flat'"}),
        {"type": "repeat", "items": "=filter(lib.sections ?? [], x => x.title != 'Recent' || config.recent)", "as": "s",
         "template": {"type": "column", "align": "start",
                      "let": {"style": "=s.style", "items": "=s.title == 'Recent' ? slice(s.items, 0, cols) : s.items"},
                      "children": [
                          # The tab already says Favorites, and without the heading they fit without scrolling.
                          below(18, text("=s.title", 20, weight="bold"), visible="=lib.tab != 'favorites'"),
                          below(10, {"type": "repeat", "direction": "wrap", "gap": 6, "items": "=s.letters", "as": "g",
                                     "template": pill("=g.label", "g.on", link("'jump/' + encode(g.key)"),
                                                      width="=floor((full + 6) / (full < 262 ? 3 : full < 480 ? 5 : 9)) - 6", size=14)},
                                visible="=len(s.letters ?? []) > 0"),
                          below(10, folders, visible="=style == 'folders'"),
                          below(10, rows("items", "cols", cover), visible="=style != 'folders' && style != 'flat' && len(items) > 0"),
                          below(10, rows("items", "fc", flat), visible="=style == 'flat' && len(items) > 0"),
                          below(8, text("=s.note ?? ''", 16, color="skin.muted"), visible="=s.note != null")]}},
        pager,
        below(18, box(text("Show more", 17, weight="bold"), height=48, width=200, radius=24, align="center",
                      fill=GLASS, border=RIM, border_width=1, tap=link("'more'")), visible="=lib.more == true"),
        below(24, text("=lib.note ?? ''", 18, color="skin.muted"), visible="=lib.note != null"),
    ],
}

# ---- The Music page: the player and the rooms on the left, Favorites on the right ----

SCRIM = "rgba(10,8,8,0.55)"
# White on a cover, which is darkened behind the words. Without a cover the card shows, light or dark as the skin has it.
ON_COVER = "=art != null ? '#FFFFFF' : skin.text"
def key(icon, tap, size=52, icon_size=28, color="#FFFFFF", **extra):
    return box({"type": "icon", "icon": icon, "size": icon_size, "color": color},
               **{"width": size, "height": size, "radius": size / 2, "align": "center", "fill": SCRIM, "tap": tap, **extra})


player = {"type": "stack", "width": "=pw", "height": "=ph", "children": [
    box(width="=pw", height="=ph", radius=20, fill="skin.card", border="skin.border", border_width=1),
    {"type": "image", "src": "='' + art", "width": "=pw", "height": "=ph", "fit": "cover", "radius": 20, "visible": "=art != null"},
    # Dark behind the words at the top and the foot, so white reads on a white cover too. The stops are evenly spaced:
    # the room and its volume end at a fifth of the height, and the title starts at half.
    box(width="=pw", height="=ph", radius=20, visible="=art != null",
        fill={"gradient": {"type": "linear", "begin": "top-center", "end": "bottom-center",
                           "colors": [f"rgba(10,8,8,{a})" for a in (0.72, 0.68, 0.22, 0.40, 0.66, 0.82, 0.92)]}}),
    box({"type": "column", "align": "start", "children": [
        {"type": "row", "gap": "=pw < 300 ? 4 : 8", "fill": True, "children": [
            {"type": "column", "flex": 1, "align": "start", "children": [
                text("=rm.group ? 'Group · ' + rm.name : (rm.name ?? '')", "=pw < 300 ? 15 : 19", weight="bold", color=ON_COVER),
                text("=level == null ? '' : muted ? 'Muted' : level + '%'", 17, weight="medium", color=ON_COVER)]},
            key("=muted ? 'mdi:volume-off' : 'mdi:volume-high'", link("'mute'"), visible="=level != null", width="=keySize"),
            key("mdi:minus", link("'volume/down'"), visible="=level != null", width="=keySize"),
            key("mdi:plus", link("'volume/up'"), visible="=level != null", width="=keySize")]},
        {"type": "spacer", "size": "=ph - 32 - 52 - 146"},
        box(text("=title ?? (offer != null ? offer.room + ' is playing' : 'Nothing playing')", 25, weight="bold", color=ON_COVER), width="=pw - 32", height=34, align="left"),
        box(text("=title != null ? rm.artist ?? '' : offer != null ? offer.note ?? offer.song : rm.note ?? ''", 17, color="=art != null ? '#F0ECE6' : skin.muted"), width="=pw - 32", height=24, align="left"),
        box({"type": "slider", "value": "=clamp((rm.began == null ? (rm.elapsed ?? 0) : now.second * 0 + now.ms / 1000 - rm.began), 0, end)",
             "min": 0, "max": "=end", "step": 1, "height": 14, "radius": 7, "color": ON_COVER,
             "track": "=art != null ? 'rgba(255,255,255,0.32)' : skin.border",
             "on_change": link("'playPause/seek/' + rm.seekKey + '/' + round(value)"),
             "visible": "=title != null && rm.duration > 1"}, height=16, width="=pw - 32", align="center"),
        box({"type": "row", "gap": "=max(0, min(26, floor((pw - 222) / 2)))", "children": [
            key("mdi:skip-previous", link("'previous'"), 60, 38, color=ON_COVER, fill=CLEAR),
            box({"type": "icon", "icon": "=playing ? 'mdi:pause' : 'mdi:play'", "size": 42, "color": "=art != null ? '#141312' : skin.background"},
                width=70, height=70, radius=35, align="center", fill="=art != null ? '#F4F0E8' : skin.text", tap=link("'playPause'")),
            key("mdi:skip-next", link("'next'"), 60, 38, color=ON_COVER, fill=CLEAR)]},
            width="=pw - 32", height=72, align="center", opacity="=title == null ? 0.4 : 1", visible="=offer == null"),
        # Music in another room, while this one plays nothing: play it here too, or bring it here.
        box({"type": "row", "gap": 12, "children": [
            pill("Join", "true", link("'join/' + encode(offer.key) + '/' + encode(rm.selected)"), width="=floor((pw - 44) / 2)", height=56, size=18),
            pill("Move here", "false", link("'move/' + encode(offer.key) + '/' + encode(rm.selected)"), width="=floor((pw - 44) / 2)", height=56, size=18)]},
            width="=pw - 32", height=72, align="center", visible="=offer != null")]},
        width="=pw", height="=ph", padding=16)],
    "tap": {"action": "player", "command": "now_playing"}}


def chip(label, on, tap, width="=floor((pw - 8) / 2)", icon=None, shown="true", **extra):
    return box({"type": "row", "children": [
        box({"type": "icon", "icon": icon or "mdi:equalizer", "size": 18, "color": f"={on} ? skin.background : skin.fill" if not icon else "skin.text"},
            margin=[0, 4, 0, 0], visible=f"={shown}"),
        text(label, f"=len({label[1:]}) > 14 ? 12 : 15" if label[0] == "=" else 15, weight="bold", color=f"={on} ? skin.background : skin.text")]},
        width=width, height=46, radius=14, align="center", fill=f"={on} ? skin.text : '{GLASS}'", border=RIM, border_width=1, tap=tap, **extra)


def room_chips(first):
    return box({"type": "repeat", "direction": "row", "gap": 8, "as": f"c{first}", "items": f"=slice(places, {first}, {first + 2})",
                "template": box(chip("=c.name", "c.on", link("'room/' + encode(c.key)"), shown="c.playing"), let={"c": f"=c{first}"})},
               margin=[0, 0, 8, 0], visible=f"=len(places) > {first}")


# Keep the room manager reachable even on a joined speaker.
OFF = {"type": "row", "gap": 6, "let": {"part": "=rm.follows != null",
       "cw": "=part ? floor((pw - 12) / 3) : floor((pw - 6) / 2)"}, "children": [
    chip("Rooms", "false", link("'room/manage/open'"), width="=cw", icon="mdi:speaker-multiple", shown="cw >= 102"),
    chip("Leave", "false", link("'leave/' + encode(rm.selected) + '/' + encode(rm.target)"), width="=cw", icon="mdi:link-variant-off", shown="cw >= 98", visible="=part"),
    chip("=cw < 90 ? 'Off' : 'Music off'", "false", link("'off'"), width="=cw", icon="mdi:power", shown="cw >= 118")]}
rooms = {"type": "column", "align": "start", "children": [room_chips(0), room_chips(2), OFF]}

# Portrait: the rooms in one row, Music off under them. A phone has no room for that and keeps two beside each other.
rooms_tall = {"type": "column", "align": "start", "visible": "=!slim", "children": [
    box({"type": "repeat", "direction": "row", "gap": 8, "as": "c", "items": "=places",
         "template": chip("=c.name", "c.on", link("'room/' + encode(c.key)"), width="=floor((pw - 8 * (len(places) - 1)) / max(len(places), 1))", shown="c.playing")},
        margin=[0, 0, 8, 0], visible="=len(places) > 0"), OFF]}

browse = {"type": "column", "align": "start", "tap": {"action": "navigate", "navigation_path": "=config.browse ?? ''"}, "children": [
    box({"type": "icon", "icon": "mdi:magnify", "size": "=w * 0.4", "color": "skin.text"},
        width="=w", height="=w", radius=14, align="center", fill=GLASS, border=RIM, border_width=1),
    {"type": "spacer", "size": 4},
    text("Browse", 15, weight="bold")]}
# A cover as in the browser, with the state on the cover instead of a line under the name.
small = box({"type": "column", "align": "start", "children": [
    {"type": "stack", "width": "=w", "height": "=w", "children": picture("w", 14, 44)},
    {"type": "spacer", "size": 4},
    box(text("=st == 'starting' ? 'Starting…' : st == 'playing' ? 'Playing' : st == 'failed' ? 'Didn’t start' : pname", 15, weight="bold",
             color="=st == 'playing' ? skin.fill : st == 'failed' ? '#FFB74D' : skin.text"), width="=w", height=20, align="left")]},
    width="=w", let={**ITEM, **STATE}, tap=PLAY)

favorites = box({"type": "column", "align": "start", "gap": 10, "children": [
    {"type": "row", "fill": True, "gap": 6, "children": [
        text("=shows == 'recent' ? 'Recent' : shows == 'playlists' ? 'Playlists' : 'Favorites'", 20, weight="bold", flex=1),
        queue_button("music")]},
    # The cell after the last cover is Browse.
    {"type": "repeat", "items": "=filter(slice(steps, 0, deep), i => i * cols <= len(cells))", "as": "r", "gap": 14, "template":
        {"type": "repeat", "direction": "row", "gap": "=gap", "as": "n",
         "items": "=filter(slice(steps, r * cols, (r + 1) * cols), i => i <= len(cells))",
         "template": {"type": "column", "align": "start", "let": {"p": "=cells[n]"}, "children": [
             {**small, "visible": "=n < len(cells)"}, {**browse, "visible": "=n == len(cells)"}]}}},
    text("=(shows == 'recent' ? data.fav.recentNote : shows == 'playlists' ? data.fav.listsNote : data.fav.note) ?? ''", 16, color="skin.muted", visible="=len(cells) == 0")]},
    width="=cols * w + (cols - 1) * gap", align="top-left")

music = {
    "type": "column", "shell": False, "align": "start",
    "let": {
        "ui": "=data.ui", "steps": "=data.lib.steps ?? []", "style": "='cover'", "rm": "=data.room",
        # One room needs no button.
        "places": "=len(rm.rooms ?? []) > 1 ? rm.rooms : []",
        "full": room_for("music"), "gap": "=12",
        # Nothing tells a card how high the page is, so this is the screen less a usual bar at the top and the bottom.
        "page": "=config.height ?? max((data.lib.height ?? 600) - 95, 280)",
        # A card that is taller than wide gets the player on top and the favorites below it.
        "tall": "=full < 520 || (data.lib.height ?? 0) > (data.lib.width ?? 961)",
        # Beside the player: the covers as high as the rows allow, but the player keeps 320.
        "slim": "=full < 480",
        "lines": "=page < 400 ? 2 : 3",
        "high": "=floor((page - 36 - 14 * (lines - 1)) / lines) - 24",
        "cols": "=slim ? 3 : tall || full >= 776 ? 4 : full >= 664 ? 3 : 2",
        "w": "=tall ? floor((full - gap * (cols - 1)) / cols) : min(high, floor((full - 340 - gap * (cols - 1)) / cols))",
        "pw": "=tall ? full : full - 20 - cols * w - (cols - 1) * gap",
        "keySize": "=pw < 300 ? 40 : 52", "end": "=max(1, ceil(rm.duration ?? 1) - 1)",
        "ph": "=tall ? floor(max(min(full * 0.75, page * 0.38), 236)) : max(236, page - 46 - ceil(len(places) / 2) * 54 - 12)",
        "deep": "=tall ? clamp(floor((page - ph - (slim ? 208 : 154)) / (w + 38)), 1, 5) : lines",
        "muted": "=rm.muted == true", "level": "=rm.level",
        "playing": "=rm.playing == true", "title": "=rm.title", "art": "=rm.art",
        "offer": "=rm.title == null ? rm.offer : null",
        "shows": "=config.show ?? 'favorites'",
        "cells": "=slice((shows == 'recent' ? data.fav.recent : shows == 'playlists' ? data.fav.lists : data.fav.items) ?? [], 0, cols * deep - 1)",
    },
    "children": [
        ruler("music"),
        {"type": "row", "align": "start", "gap": 20, "visible": "=!tall", "children": [
            {"type": "column", "align": "start", "gap": 12, "children": [player, rooms]}, favorites]},
        {"type": "column", "align": "start", "gap": 16, "visible": "=tall", "children": [player, rooms_tall, {**rooms, "visible": "=slim"}, favorites]},
    ],
}

for name, template in (("browser", card), ("music", music)):
    ruler_block, *body = template["children"]
    if name == "browser":
        body = [browser_player, details, {"type": "column", "align": "start", "children": body, "visible": "=lib.detail == null"}]
    visible = f"=data.queue.view != '{name}'"
    template["children"] = [ruler_block, queue_card(name)]
    if name == "music":
        template["children"].extend([rooms_card(), sound_card()])
        visible += " && data.rooms.open != true && data.sound.open != true"
    else:
        template["children"].append(playlist_card())
        visible += " && data.editor.open != true"
    template["children"].append({"type": "column", "align": "start", "children": body, "visible": visible})
    out = Path(__file__).resolve().parents[1] / f"assets/cards/{name}.json"
    # Kiosk Satellite accepts at most 64 KiB per card, including the JSON whitespace.
    content = json.dumps(template, separators=(",", ":"), ensure_ascii=False) + "\n"
    if len(content.replace("\n", "\r\n").encode("utf-8")) > 65536:
        raise SystemExit(f"{name} exceeds the card size limit")
    out.write_text(content, encoding="utf-8")
