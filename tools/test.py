#!/usr/bin/env python3
"""Check the card templates are current, then run the plugin against a pretend Music Assistant and Home Assistant."""
import os
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from android_sdk import android_platform

root = Path(__file__).resolve().parents[1]

# The card templates are written by gen_card.py. A template edited by hand, or a script change without its output, fails here.
cards = sorted((root / 'assets/cards').glob('*.json'))
before = {card: card.read_bytes() for card in cards}
subprocess.run([sys.executable, str(root / 'tools/gen_card.py')], check=True)
stale = [card.name for card in cards if card.read_bytes() != before[card]]
if stale:
    raise SystemExit(f'Out of date: {", ".join(stale)}. tools/gen_card.py has written them again; commit the result.')

# A command the manifest doesn't list is refused by Kiosk Satellite before the plugin sees it.
import json, re
# Some kiosk versions render unsupported icons as identical circles. Keep these buttons identifiable.
def card_nodes(value):
    if isinstance(value, dict):
        yield value
        for child in value.values():
            yield from card_nodes(child)
    elif isinstance(value, list):
        for child in value:
            yield from card_nodes(child)

browser = json.loads((root / 'assets/cards/browser.json').read_text(encoding='utf-8'))
for path, labels in [('details/open/', ['•••']), ('details/favorite/', ['♥', '♡']), ('choose/playlist/', ['Save', 'Edit'])]:
    buttons = [node for node in card_nodes(browser) if path in node.get('tap', {}).get('navigation_path', '')]
    if not buttons or any(not all(label in button.get('child', {}).get('text', '') for label in labels) for button in buttons):
        raise SystemExit(f'Missing browser button label for {path}')

listed = {c['id'] for c in json.loads((root / 'kiosk-satellite-plugin.json').read_text())['commands']}
if len(listed) > 20:
    raise SystemExit('Kiosk Satellite accepts at most 20 plugin commands.')
source = (root / 'src/io/github/mjcumming/musicbrowser/MusicBrowser.java').read_text()
used = set(re.findall(r'case "(\w+)":', source.split('public void execute', 1)[1].split('private void open', 1)[0]))
if used - listed:
    raise SystemExit(f'Not in the manifest\'s commands: {", ".join(sorted(used - listed))}')

java_home = os.environ.get('JAVA_HOME')
def tool(name):
    return str(Path(java_home) / 'bin' / name) if java_home else name
# The SDK's overlay classes use Android views. The test never draws one, so the platform's stub classes are enough.
sdk_root = Path(os.environ.get('ANDROID_HOME', os.environ.get('ANDROID_SDK_ROOT', str(Path.home() / 'android-sdk'))))
try:
    platform = str(android_platform(sdk_root))
except ValueError as error:
    raise SystemExit(str(error)) from error
sources = [*sorted((root / 'sdk/src').rglob('*.java')), *sorted((root / 'src').rglob('*.java')), *sorted((root / 'tests').rglob('*.java'))]
with tempfile.TemporaryDirectory(prefix='music-browser-test-') as directory:
    subprocess.run([tool('javac'), '-nowarn', '-encoding', 'UTF-8', '-cp', platform, '-d', directory, *map(str, sources)], check=True)
    subprocess.run([tool('java'), '-cp', os.pathsep.join([directory, platform]), 'MusicBrowserTest'], check=True, cwd=root)
