package io.github.mjcumming.musicbrowser;

import static io.github.mjcumming.musicbrowser.MusicBrowser.clip;
import static io.github.mjcumming.musicbrowser.MusicBrowser.plain;
import static io.github.mjcumming.musicbrowser.MusicBrowser.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A page of Music Assistant speakers. Only the selected room's group can be edited. */
final class RoomPanel {
    private static final int PAGE = 6;
    private final MusicBrowser owner;
    private boolean open, busy;
    private int offset, revision, request;
    private String question, note, pendingAction, pendingRoom;
    private List<Object> topology;
    private Map<String, Object> shown;

    RoomPanel(MusicBrowser owner) { this.owner = owner; }
    boolean isOpen() { return open; }
    boolean ready() { return open && !busy && question == null && !owner.allRooms() && !owner.queueId().isEmpty(); }

    void close() {
        if (!open) return;
        request++;
        open = busy = false;
        topology = null;
        clearQuestion();
        shown = null;
        owner.show("rooms", Collections.singletonMap("open", false));
    }

    private void clearQuestion() {
        question = pendingAction = pendingRoom = null;
    }

    private boolean playing(String id) {
        return "playing".equals(owner.leader(id).get("playback_state"));
    }

    private boolean occupied(String id) {
        return playing(id) || "paused".equals(owner.leader(id).get("playback_state"));
    }

    /** Only dynamic sync groups can be split. Ungroup on a fixed group can stop the entire group. */
    private boolean dynamic(String id) {
        Map<?, ?> p = owner.speaker(id);
        return owner.available(id) && !"group".equals(p.get("type")) && text(p.get("active_group")).isEmpty();
    }

    /** Keep volume and track progress out of the key so quick level taps keep working. */
    private List<Object> structure(List<String> ids) {
        List<Object> state = new ArrayList<>();
        state.add(owner.current());
        state.add(owner.queueId());
        state.add(owner.allRooms());
        state.add(owner.localPlayer());
        state.add(offset);
        for (String id : ids) {
            Map<?, ?> p = owner.speaker(id);
            state.add(Arrays.asList(id, owner.name(id), p.get("synced_to"), p.get("active_group"),
                    text(p.get("group_members")), text(p.get("can_group_with")), p.get("type"),
                    p.get("playback_state"), owner.level(id) != null));
        }
        return state;
    }

    private List<String> members(List<String> ids) {
        List<String> members = new ArrayList<>();
        if (owner.allRooms() || owner.queueId().isEmpty()) return members;
        Map<?, ?> lead = owner.leader(owner.current());
        for (String id : ids) if (owner.leader(id) == lead) members.add(id);
        return members;
    }

    private List<String> adjustable(List<String> members) {
        List<String> levels = new ArrayList<>();
        for (String id : members)
            if (owner.level(id) != null && !"group".equals(owner.speaker(id).get("type"))) levels.add(id);
        return levels;
    }

    private boolean canSeparate(List<String> members) {
        String id = owner.current();
        if (members.size() < 2 || !owner.queueId().equals(id) || !dynamic(id)) return false;
        for (String member : members) if (!member.equals(id) && !owner.temporaryMember(member)) return false;
        Object reported = owner.speaker(id).get("group_members");
        return reported instanceof List && members.containsAll((List<?>) reported);
    }

    private String description(String id) {
        Map<?, ?> lead = owner.leader(id);
        String leader = text(lead.get("player_id"));
        if (leader.isEmpty()) return "Group unavailable";
        String prefix = id.equals(leader) ? (owner.grouped(id) ? "Group · " : "") : "With " + owner.name(leader) + " · ";
        Object media = lead.get("current_media");
        String title = media instanceof Map ? text(((Map<?, ?>) media).get("title")) : "";
        if (!occupied(id)) return clip(prefix + "Idle");
        return clip(prefix + (playing(id) ? "" : "Paused · ") + (title.isEmpty() ? "No title" : title));
    }

    private Map<String, Object> row(String id, List<String> members) {
        String lead = owner.queueId(), selected = owner.current();
        boolean mine = members.contains(id);
        boolean compatible = !mine && !owner.allRooms() && dynamic(lead) && dynamic(id)
                && owner.joins(lead, id) && id.equals(owner.leader(id).get("player_id"));
        boolean source = compatible && playing(id) && !owner.grouped(selected);
        Map<String, Object> row = new HashMap<>();
        row.put("id", id);
        row.put("name", clip(owner.name(id)));
        row.put("sub", description(id));
        row.put("selected", !owner.allRooms() && selected.equals(id));
        row.put("member", mine && members.size() > 1);
        row.put("level", owner.level(id));
        row.put("muted", Boolean.TRUE.equals(owner.speaker(id).get("volume_muted")));
        row.put("add", compatible && !owner.grouped(id));
        row.put("remove", mine && owner.temporaryMember(id));
        row.put("join", source);
        row.put("move", source);
        return row;
    }

    void refresh() {
        if (!open) return;
        List<String> ids = owner.rooms();
        offset = Math.min(offset, Math.max(0, ids.size() - 1) / PAGE * PAGE);
        List<Object> next = structure(ids);
        if (!next.equals(topology)) {
            topology = next;
            clearQuestion();
            if (!busy) note = null;
            revision++;
        }
        List<String> members = members(ids), levels = adjustable(members);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = offset; i < Math.min(ids.size(), offset + PAGE); i++) rows.add(row(ids.get(i), members));
        Map<String, Object> data = new HashMap<>();
        String title = owner.allRooms() ? "Everywhere" : owner.name(owner.current());
        data.put("title", title.isEmpty() ? "No speaker" : clip(title));
        data.put("open", true);
        data.put("local", !owner.localPlayer().isEmpty());
        data.put("here", !owner.allRooms() && !owner.localPlayer().isEmpty() && owner.localPlayer().equals(owner.current()));
        data.put("sound", ready());
        data.put("rows", rows);
        data.put("group", members.size() > 1);
        data.put("volume", !levels.isEmpty());
        data.put("muted", owner.muted(levels));
        data.put("solo", canSeparate(members));
        data.put("page", (offset / PAGE + 1) + " / " + Math.max(1, (ids.size() + PAGE - 1) / PAGE));
        data.put("older", offset > 0);
        data.put("newer", offset + PAGE < ids.size());
        data.put("key", String.valueOf(revision));
        data.put("confirm", question);
        data.put("busy", busy);
        data.put("note", note != null ? note : ids.isEmpty() ? "No speakers available." :
                owner.allRooms() ? "Pick a room to edit its group." : null);
        if (!data.equals(shown)) { shown = data; owner.show("rooms", data); }
    }

    void command(List<String> args) {
        String action = args.get(1);
        if ("open".equals(action) && args.size() == 2) {
            if (!open) { open = true; offset = 0; refresh(); }
            return;
        }
        if (!open || args.size() < 3 || args.size() > 5) return;
        refresh();
        if (!String.valueOf(revision).equals(args.get(2))) return;
        if ("close".equals(action)) { close(); return; }
        if (busy) return;
        boolean confirmed = question != null;
        String id = args.size() >= 4 ? args.get(3) : "";
        if (confirmed) {
            if (args.size() != 3) return;
            if ("cancel".equals(action)) { clearQuestion(); revision++; refresh(); return; }
            if (!"confirm".equals(action)) return;
            action = pendingAction;
            id = pendingRoom;
            clearQuestion();
            revision++;
        }
        List<String> ids = owner.rooms(), members = members(ids);
        if ("local".equals(action) && args.size() == 3 && !owner.localPlayer().isEmpty()) {
            String local = owner.localPlayer();
            offset = ids.indexOf(local) / PAGE * PAGE;
            owner.room(local);
            refresh();
            return;
        }
        if (!id.isEmpty() && !ids.subList(offset, Math.min(offset + PAGE, ids.size())).contains(id)) return;
        if (args.size() == 5) {
            if (action.equals("level") && owner.level(id) != null)
                owner.setLevel(id, MusicBrowser.percent(args.get(4)));
            return;
        }
        if ("older".equals(action) || "newer".equals(action)) {
            offset = Math.max(0, offset + ("older".equals(action) ? -PAGE : PAGE));
            refresh();
            return;
        }
        if ("pick".equals(action) && !id.isEmpty()) {
            owner.room(id);
            refresh();
            return;
        }
        if (Arrays.asList("mute", "up", "down").contains(action)) {
            if (id.isEmpty() ? members.size() < 2 : owner.level(id) == null) return;
            List<String> targets = id.isEmpty() ? adjustable(members) : Collections.singletonList(id);
            if ("mute".equals(action)) owner.mute(targets);
            else owner.volume("up".equals(action), targets);
            return;
        }
        if ("solo".equals(action)) {
            if (!id.isEmpty() || !canSeparate(members)) return;
        } else if (id.isEmpty() || !Arrays.asList("join", "move", "add", "remove").contains(action)
                || !Boolean.TRUE.equals(row(id, members).get(action))) return;
        if (!confirmed) {
            String here = clip(owner.name(owner.current())), other = clip(owner.name(id));
            switch (action) {
                case "solo": question = "Keep " + here + " playing alone? The other speakers will leave this group."; break;
                case "move": question = "Move the queue from " + other + " to " + here + "? Playback will stop in " + other + " and replace the queue in " + here + "."; break;
                case "add": if (occupied(id)) question = "Replace playback in " + other + " with the music from " + here + "?"; break;
                case "join": if (occupied(owner.current())) question = "Switch " + here + " to the music from " + other + "?"; break;
                default: break;
            }
            if (question != null) {
                pendingAction = action;
                pendingRoom = id;
                note = null;
                revision++;
                refresh();
                return;
            }
        }
        change(action, id, members);
    }

    private void change(String action, String id, List<String> members) {
        String command = "players/cmd/set_members";
        Map<String, Object> params = new HashMap<>();
        switch (action) {
            case "move":
                command = "player_queues/transfer";
                params.put("source_queue_id", id);
                params.put("target_queue_id", owner.current());
                params.put("auto_play", true);
                break;
            case "remove":
                command = "players/cmd/ungroup";
                params.put("player_id", id);
                break;
            case "solo":
                members.remove(owner.current());
                params.put("target_player", owner.current());
                params.put("player_ids_to_remove", members);
                break;
            case "add": case "join":
                boolean join = "join".equals(action);
                params.put("target_player", join ? id : owner.queueId());
                params.put("player_ids_to_add", Collections.singletonList(join ? owner.current() : id));
                break;
            default: return;
        }
        busy = true;
        note = "Updating…";
        revision++;
        refresh();
        int mine = ++request;
        final List<Object> expected = topology;
        owner.changeRooms(command, params, () -> mine == request && expected.equals(structure(owner.rooms())),
            (ok, data, reason) -> owner.later(() -> {
                if (mine != request || !open) return;
                busy = false;
                revision++;
                note = ok ? null : plain(reason).isEmpty() ? "Couldn’t update the rooms." : clip(plain(reason));
                refresh();
                if (ok) owner.loadPlayers("");
            }));
    }
}
