"""The playlist editor replaces the browser until Back."""


def _button(action, label, width, visible=None, *, item=False, icon=False):
    path = f"='ks://plugin/music-browser/details/edit/{action}/' + ed.key"
    if item:
        path += " + '/' + entry.index"
    tap = {"action": "navigate", "navigation_path": path}
    if action == "create":
        tap["navigation_path"] += " + '/' + encode(value)"
        tap["input"] = {"type": "text", "title": "New playlist name", "max_length": 80}
    child = ({"type": "icon", "icon": label, "size": 24, "color": "skin.text"} if icon else
             {"type": "text", "text": label, "size": 15, "weight": "bold", "max_lines": 1})
    return {"type": "box", "align": "center", "width": width, "height": 44, "radius": 22,
            "fill": "skin.card", "border": "skin.border", "border_width": 1,
            "child": child, "tap": tap, **({"visible": "=" + visible} if visible else {})}


def playlist_card():
    controls = {"type": "row", "gap": 6, "children": [
        _button("add", "Add", 72, "ed.picking", item=True),
        _button("up", "mdi:arrow-up", 44, "entry.up", item=True, icon=True),
        _button("down", "mdi:arrow-down", 44, "entry.down", item=True, icon=True),
        _button("remove", "Remove", 88, "entry.remove", item=True)]}
    title = {"type": "column", "align": "start", "flex": 1, "children": [
        {"type": "text", "text": "=entry.title", "size": 17, "weight": "bold", "max_lines": 2},
        {"type": "text", "text": "=entry.sub", "visible": "=entry.sub != ''",
         "size": 14, "color": "skin.muted", "max_lines": 1}]}
    row = {"type": "box", "width": "=full", "padding": 8, "radius": 14, "fill": "skin.card",
           "child": {"type": "column", "align": "start", "children": [
               {"type": "row", "align": "center", "gap": 8, "fill": True, "children": [
                   title, {**controls, "visible": "=full >= 440"}]},
               {**controls, "visible": "=full < 440", "margin": [6, 0, 0, 0]}]}}
    return {"type": "column", "align": "start", "gap": 8, "visible": "=data.editor.open == true",
            "let": {"ed": "=data.editor"}, "children": [
                {"type": "row", "gap": 8, "children": [
                    _button("back", "Back", 76),
                    _button("refresh", "Refresh", 96, "!ed.busy && !ed.confirm")]},
                {"type": "text", "size": 19, "weight": "bold", "max_lines": 2,
                 "text": "=ed.picking ? 'Add to playlist · ' + ed.title : ed.title"},
                {"type": "text", "size": 16, "text": "=ed.note", "max_lines": 8, "visible": "=ed.note != ''"},
                _button("create", "Create and add", 156, "ed.picking && ed.ready"),
                {"type": "row", "gap": 8, "visible": "=ed.confirm", "children": [
                    _button("cancel", "Cancel", 92), _button("confirm", "Remove", 100)]},
                {"type": "repeat", "gap": 6, "items": "=ed.items ?? []", "as": "entry", "template": row},
                {"type": "row", "gap": 8, "visible": "=ed.previous || ed.next", "children": [
                    _button("previous", "Previous", 100, "ed.previous"),
                    _button("next", "Next", 84, "ed.next")]}]}
