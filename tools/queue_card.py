"""The same Music Assistant queue can take the place of either dashboard card."""

LINK = "ks://plugin/music-browser/"


def _tap(action, item=False):
    if action == "close":
        path = LINK + "queue/close"
    else:
        path = f"='{LINK}queue/{action}/' + encode(q.id)"
        if item:
            path += " + '/' + encode(entry.id)"
    return {"action": "navigate", "navigation_path": path}


def _text(label, size=16, color="skin.text", **more):
    return {"type": "text", "text": label, "size": size, "weight": "medium", "color": color, "max_lines": 1, **more}


def _row(*children, gap=6, **more):
    return {"type": "row", "align": "center", "gap": gap, "children": list(children), **more}


def _box(child, **more):
    return {"type": "box", "align": "center", "child": child, **more}


def _button(action, icon=None, *, label=None, width=44, on=None, item=False, **more):
    color = f"={on} ? skin.background : skin.text" if on else "skin.text"
    fill = f"={on} ? skin.text : skin.card" if on else "skin.card"
    child = _text(label, 15, color, weight="bold") if label else {"type": "icon", "icon": icon, "size": 24, "color": color}
    return _box(child, width=width, height=44, radius=22, fill=fill, border="skin.border", border_width=1,
                tap=_tap(action, item), **more)


def _entry():
    # The title plays this exact queue item. The edit buttons are separate tap targets.
    title = _box(_row(
        _box(_text("='' + entry.index", 14, "=entry.current ? skin.background : skin.muted"), width=38),
        {"type": "column", "align": "start", "flex": 1, "children": [
            _text("=entry.name", 16, "=entry.current ? skin.background : skin.text", weight="bold"),
            _text("=entry.sub ?? ''", 14, "=entry.current ? skin.background : skin.muted", visible="=(entry.sub ?? '') != ''")]},
        fill=True), flex=1, height=46, align="left", tap=_tap("play", item=True))
    # Leave space for unavailable moves so a finger on Down never lands on Remove after a reorder.
    edit = _row(_box(_button("next", label="Next", width=62, item=True, visible="=entry.canMoveUp"), width=62),
                _box(_button("up", "mdi:arrow-up", item=True, visible="=entry.canMoveUp"), width=44),
                _box(_button("down", "mdi:arrow-down", item=True, visible="=entry.canMoveDown"), width=44),
                _button("remove", "mdi:trash-can-outline", item=True), gap=4)
    return _box({"type": "column", "align": "end", "children": [
        _row(title, {**edit, "visible": "=entry.editable && !narrow"}, fill=True),
        {**edit, "visible": "=entry.editable && narrow"}]},
        width="=full", radius=14, padding=[0, 6, 0, 6], fill="=entry.current ? skin.text : skin.card")


def queue_card(view):
    """Insert beneath the parent card's width ruler, with full set to the card width."""
    modes = _row(_button("shuffle", "mdi:shuffle", on="q.shuffle"),
                 _button("repeat", "=q.repeat == 'one' ? 'mdi:repeat-once' : 'mdi:repeat'", on="q.repeat == 'all' || q.repeat == 'one'"),
                 _button("clear", label="Clear", width=76))
    header = _row(
        _button("close", "mdi:arrow-left"),
        {"type": "column", "align": "start", "flex": 1, "children": [
            _text("=q.total > 0 ? 'Queue · ' + q.total : 'Queue'", 18, weight="bold"),
            _text("=q.name ?? ''", 14, "skin.muted")]},
        _button("refresh", "mdi:refresh", visible="=(q.id ?? '') != '' && !q.confirm"),
        {**modes, "visible": "=ready && !narrow"}, fill=True)

    # At 224 wide the five transport buttons still have 40 each.
    transport = _row(_button("previous", "mdi:skip-previous", width="=keyWidth"),
                     _button("back15", label="−15s", width="=keyWidth"),
                     _button("playPause", "=data.room.playing ? 'mdi:pause' : 'mdi:play'", width="=keyWidth", on="true"),
                     _button("forward30", label="+30s", width="=keyWidth"),
                     _button("skipNext", "mdi:skip-next", width="=keyWidth"), gap=5)
    pager = _row(
        _box(_button("older", "mdi:chevron-left", visible="=q.older"), width=44),
        _box(_text("='' + tracks[0].index + '–' + tracks[len(tracks) - 1].index", 15), width=104),
        _box(_button("newer", "mdi:chevron-right", visible="=q.newer"), width=44))
    confirm = {"type": "column", "align": "center", "gap": 12, "children": [
        _text("Stop playback and clear the queue?", 18, max_lines=2, align="center"),
        _row(_button("confirm", label="Clear", width=100), _button("cancel", label="Cancel", width=100, on="true"))]}
    duration = _button("sleep", label="=mins == 0 ? 'Off' : mins + 'm'", width="=min(66, floor((full - 64) / 4))",
                       on="mins == 0 && q.sleep == 0")
    duration["tap"]["navigation_path"] += " + '/' + mins"
    sleep = _row(
        _text("=q.sleep > 0 ? (full < 330 ? q.sleep + 'm left' : 'Sleep in ' + q.sleep + ' min') : 'Sleep'",
              15, weight="bold", flex=1, max_lines=2),
        {"type": "repeat", "direction": "row", "gap": 4, "as": "mins", "items": "=q.durations ?? []",
         "template": duration}, gap=4, fill=True)
    return {
        "type": "column", "align": "start", "visible": f"=data.queue.view == '{view}'",
        "let": {"q": "=data.queue", "tracks": "=q.items ?? []", "narrow": "=full < 500",
                "keyWidth": "=min(48, floor((full - 20) / 5))",
                "ready": "=!q.confirm && len(tracks) > 0", "paged": "=ready && (q.older || q.newer)"},
        "children": [
            _box(header, width="=full", height=44),
            _box(confirm, width="=full", margin=[18, 0, 0, 0], visible="=q.confirm"),
            _box(_row(transport, {**pager, "visible": "=paged && !narrow"}, fill=True, gap=0,
                      justify="=paged && !narrow ? 'between' : 'center'"), width="=full", margin=[6, 0, 0, 0], visible="=ready"),
            _box(modes, width="=full", margin=[6, 0, 0, 0], visible="=ready && narrow"),
            _box(sleep, width="=full", margin=[6, 0, 0, 0], visible="=!q.confirm && q.sleep != null && (ready || q.sleep > 0)"),
            _box(_text("=q.note ?? ''", 16, max_lines=4), width="=full", align="left",
                 margin=[8, 0, 0, 0], visible="=(q.note ?? '') != ''"),
            _box({"type": "repeat", "items": "=tracks", "as": "entry", "gap": 4, "template": _entry()},
                 width="=full", margin=[6, 0, 0, 0], visible="=ready"),
            _box(pager, width="=full", margin=[6, 0, 0, 0], visible="=paged && narrow"),
        ],
    }
