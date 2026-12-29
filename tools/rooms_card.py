"""The Music page's room picker, group controls and individual speaker levels."""

LINK = "ks://plugin/music-browser/room/manage/"


def _tap(action, speaker=False):
    verb = "(place.remove ? 'remove' : 'add')" if action == "membership" else f"'{action}'"
    path = f"=roomPath + {verb} + " + ("target" if speaker else "token")
    return {"action": "navigate", "navigation_path": path}


def _row(*children, gap=4, **extra):
    return {"type": "row", "align": "center", "gap": gap, "children": list(children), **extra}


def _box(child, **extra):
    return {"type": "box", "align": "center", "child": child, **extra}


def _text(value, size=16, color="skin.text", **extra):
    return {"type": "text", "text": value, "size": size, "color": color, "max_lines": 1, **extra}


def _button(action, label=None, *, icon=None, width=42, speaker=False, primary=False, **extra):
    ink = "skin.background" if primary else "skin.text"
    face = (_text(label, 14, ink, weight="bold") if label else
            {"type": "icon", "icon": icon, "size": 23, "color": ink})
    return _box(face, width=width, height=42, radius=21, fill="skin.text" if primary else "skin.card",
                border="skin.border", border_width=1, tap=_tap(action, speaker), **extra)


def _mute(speaker):
    muted = "place.muted" if speaker else "panel.muted"
    return _button("mute", icon=f"={muted} ? 'mdi:volume-off' : 'mdi:volume-high'", speaker=speaker)


def _speaker():
    # Tap the name to change the selection. Volume and group actions never select a room.
    name = _box(_row(
        {"type": "icon", "icon": "=place.selected ? 'mdi:check-circle' : 'mdi:link-variant'",
         "size": 22, "color": "skin.primary", "visible": "=place.selected || place.member"},
        {"type": "column", "align": "start", "flex": 1, "children": [
            _text("=place.name", 17, weight="bold"),
            _text("=place.sub", 14, "skin.muted")]}, fill=True, gap=6),
        align="left", flex=1, height=46, tap=_tap("pick", True))
    # On a separate line the slider gets the whole width except the mute button and percentage.
    slider = {"type": "slider", "value": "=place.level", "min": 0, "max": 100, "step": 1,
              "on_change": {"action": "navigate", "navigation_path": "=roomPath + 'level' + target + '/' + round(value)"}}
    level = _row(_mute(True), _box(slider, width="=small ? full - 118 : min(180, floor(full * 0.26))", height=42),
                 _box(_text("=place.level + '%'", 15, weight="bold"), width=48))
    # Adding a room to this group and leaving the group are mutually exclusive.
    actions = _row(
        _button("membership", "=place.remove ? (place.selected ? 'Leave' : 'Remove') : 'Add'",
                speaker=True, width="=place.remove ? 82 : 52", visible="=place.add || place.remove"),
        _button("join", "Join", speaker=True, width=54, visible="=place.join"),
        _button("move", "Move here", speaker=True, width=88, visible="=place.move"))
    return _box({"type": "column", "align": "end", "children": [
        _row(name, {**level, "visible": "=place.level != null && !small"},
             {**actions, "visible": "=hasActions && wide"}, fill=True, gap=6),
        _box(level, visible="=place.level != null && small", margin=[4, 0, 0, 0]),
        _box(actions, visible="=hasActions && !wide", margin=[4, 0, 0, 0])]},
        let={"hasActions": "=place.add || place.remove || place.join || place.move",
             "target": "=token + '/' + encode(place.id)"},
        width="=full", padding=[6, 8, 6, 8], radius=14, fill="skin.card",
        border="=place.selected ? skin.primary : skin.border", border_width="=place.selected ? 2 : 1")


def rooms_card():
    """Insert beside the queue in a card with full set to its available width."""
    header = _row(
        _button("close", icon="mdi:arrow-left"),
        _text("Rooms", 20, weight="bold", flex=1),
        _button("solo", "Separate", width=86, visible="=ready && panel.solo"),
        fill=True, gap=6)
    group = _row(_text("=small ? 'Group' : 'Group volume'", 16, weight="bold", flex=1),
                 _row(_mute(False), _button("down", icon="mdi:minus"), _button("up", icon="mdi:plus")), fill=True)
    shortcuts = _row(_button("local", "This kiosk", width=106, visible="=panel.local"),
                     _box(_text("Sound", 15, weight="bold"), width=88, height=42, radius=21, fill="skin.card",
                          border="skin.border", border_width=1, visible="=panel.sound",
                          tap={"action": "navigate", "navigation_path": "ks://plugin/music-browser/room/sound/open"}))
    confirm = {"type": "column", "align": "center", "gap": 12, "children": [
        _text("=panel.confirm", 17, max_lines=8, align="center"),
        _row(_button("cancel", "Cancel", width=96, primary=True), _button("confirm", "Confirm", width=96), gap=8)]}
    pager = _row(_box(_button("older", icon="mdi:chevron-left", visible="=panel.older"), width=42),
                 _box(_text("=panel.page", 15), width=94),
                 _box(_button("newer", icon="mdi:chevron-right", visible="=panel.newer"), width=42))
    return {
        "type": "column", "align": "start", "visible": "=data.rooms.open == true && data.sound.open != true",
        "let": {"panel": "=data.rooms", "wide": "=full >= 640", "small": "=full < 380",
                "roomPath": f"='{LINK}'", "token": "='/' + encode(panel.key)",
                "question": "=(panel.confirm ?? '') != ''", "ready": "=!question && !panel.busy"},
        "children": [
            _box(header, width="=full"),
            _box(_text("=(panel.here ? 'This kiosk · ' : 'Selected · ') + panel.title", 17, weight="bold", max_lines=2),
                 width="=full", align="left", margin=[6, 0, 0, 0]),
            _box(shortcuts, align="left", visible="=ready && (panel.local || panel.sound)", margin=[6, 0, 0, 0]),
            _box(confirm, width="=full", visible="=question && !panel.busy", margin=[16, 0, 0, 0]),
            _box(_text("=panel.note ?? 'Updating…'", 16, max_lines=4), width="=full", align="left",
                 visible="=panel.busy || (panel.note ?? '') != ''", margin=[6, 0, 0, 0]),
            _box(_text("Tap a name to select a room. Add sends its music to the other room. Join brings the other room’s music here.", 14,
                       "skin.muted", max_lines=4), width="=full", align="left", visible="=ready", margin=[4, 0, 0, 0]),
            _box(group, width="=full", visible="=ready && panel.group && panel.volume", margin=[6, 0, 0, 0]),
            _box({"type": "repeat", "items": "=panel.rows ?? []", "as": "place", "gap": 6, "template": _speaker()},
                 width="=full", visible="=ready", margin=[8, 0, 0, 0]),
            _box(pager, width="=full", visible="=ready && (panel.older || panel.newer)", margin=[8, 0, 0, 0]),
        ],
    }
