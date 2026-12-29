# 0009. Guard DJ Preview with an explicit Bluetooth selection

- Status: Accepted
- Date: 2026-12-28

## Context

A listener preparing a queue wants to check a song privately while music continues elsewhere. Android can switch a disconnected Bluetooth output to the kiosk speaker. A requested output can differ from the active route. The card SDK supplies an Android context through a native overlay.

## Decision

Keep the DJ preference across restarts and the selected headset only for the monitored session. Use a visible device picker and session indicator. Start the preview player at zero volume, verify the selected route and monitor it. On route loss, silence and release the player immediately and require a new selection.

## Consequences

DJ Preview requires the overlay capability and Android 9 or later. A2DP can describe a speaker, so the listener confirms the device. Android delivers route events asynchronously. A late system event could allow a brief sound before the app can react. Hardware testing is needed for any specific kiosk and headset.

## Alternatives considered

Relying on the kiosk's media output alone can send audio to the speaker after a disconnect. Changing global routing or volume could disrupt unrelated playback.
