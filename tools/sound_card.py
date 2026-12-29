"""The selected speaker's native tone controls and sound modes."""

from rooms_card import _box, _row, _text


def _button(action, label=None, icon=None, primary=False, **options):
    path = f"=soundPath + '{action}/' + sound.key"
    if icon:
        path += " + '/' + setting.index"
    ink = "skin.background" if primary else "skin.text"
    face = ({"type": "icon", "icon": icon, "size": 23, "color": ink} if icon else
            _text(label, 15, ink, weight="bold"))
    return _box(face, width=44 if icon else 96, height=44, radius=22, fill="skin.text" if primary else "skin.card",
                border="skin.border", border_width=1, tap={"action": "navigate", "navigation_path": path}, **options)


def sound_card():
    """Use the Music page width and the dashboard's button and text colors."""
    setting = _box(_row(
        _box(_button("down", icon="=setting.mode ? 'mdi:chevron-left' : 'mdi:minus'", visible="=setting.down"), width=44),
        {"type": "column", "align": "center", "flex": 1, "children": [
            _text("=setting.name", 15, "skin.muted"),
            _text("=setting.value", 17, "=setting.changed ? skin.primary : skin.text", weight="bold",
                  align="center", max_lines=2)]},
        _box(_button("up", icon="=setting.mode ? 'mdi:chevron-right' : 'mdi:plus'", visible="=setting.up"), width=44),
        fill=True), width="=min(full, 500)", fill="skin.card", radius=14, padding=[6, 6, 6, 6])
    actions = _row(_button("cancel", "=sound.dirty ? 'Cancel' : 'Rooms'"),
                   _button("apply", "Apply", primary=True, visible="=sound.dirty"),
                   _button("reload", "Reload", visible="=len(controls) == 0"), gap=8)
    return {
        "type": "column", "align": "center", "gap": 10, "visible": "=data.sound.open == true",
        "let": {"sound": "=data.sound", "controls": "=sound.rows ?? []",
                "soundPath": "='ks://plugin/music-browser/room/sound/'"},
        "children": [
            _box(_text("='Sound · ' + sound.title", 19, weight="bold"), width="=full"),
            _box(_text("=sound.note", 16, align="center", max_lines=6), width="=min(full, 500)",
                 visible="=(sound.note ?? '') != ''"),
            {"type": "repeat", "items": "=controls", "as": "setting", "gap": 6, "template": setting},
            _box(actions, width="=full", visible="=!sound.busy"),
        ],
    }
