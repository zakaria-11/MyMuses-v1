package id.jek.museng;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Local team workspace: rooms/divisions, room messages, polls,
 * approval cards, content stock board, and a skill library.
 * Messages are relayed to member Muse accounts through the normal
 * broadcast queue; the room itself is stored on-device.
 */
public final class TeamData {

    public static final class Room {
        public String id;
        public String name;
        public String division = "";
        public final List<String> memberIds = new ArrayList<>();
    }

    public static final class Message {
        public String id;
        public String roomId;
        public String author;
        public String text;
        public long ts;
    }

    public static final class Poll {
        public String id;
        public String roomId;
        public String question;
        public final List<String> options = new ArrayList<>();
        public final Map<String, Integer> votes = new HashMap<>(); // voter -> option idx
        public long ts;

        public int votesFor(int idx) {
            int n = 0;
            for (int v : votes.values()) if (v == idx) n++;
            return n;
        }
    }

    public static final class Approval {
        public String id;
        public String title;
        public String detail = "";
        public String accountId = "";
        public String status = "menunggu"; // menunggu | disetujui | ditolak
        public long ts;
        public int repeats = 1; // deduped re-reports of the same card
    }

    public static final class Stock {
        public String id;
        public String title;
        public String status = "menunggu"; // menunggu | acc | tayang
        public String accountId = "";
        public long ts;
    }

    public static final class Skill {
        public String id;
        public String title;
        public String body;
        public String category = "";
    }

    private final SharedPreferences prefs;
    public final List<Room> rooms = new ArrayList<>();
    public final List<Message> messages = new ArrayList<>();
    public final List<Poll> polls = new ArrayList<>();
    public final List<Approval> approvals = new ArrayList<>();
    public final List<Stock> stock = new ArrayList<>();
    public final List<Skill> skills = new ArrayList<>();

    public TeamData(Context ctx) {
        prefs = ctx.getSharedPreferences("museng_team", Context.MODE_PRIVATE);
        load();
        // Migration: collapse duplicate approval rows stacked by older
        // versions and drop expired pending entries. Only the approval
        // list is touched; accounts/sessions/settings are untouched.
        if (migrateApprovals(System.currentTimeMillis()) > 0) {
            save();
        }
        if (rooms.isEmpty()) {
            Room main = new Room();
            main.id = "main";
            main.name = "Muse Talk";
            main.division = "Semua akun";
            rooms.add(main);
            save();
        }
    }

    public Room roomById(String id) {
        for (Room r : rooms) if (r.id.equals(id)) return r;
        return rooms.isEmpty() ? null : rooms.get(0);
    }

    public List<Message> messagesIn(String roomId) {
        List<Message> out = new ArrayList<>();
        for (Message m : messages) if (m.roomId.equals(roomId)) out.add(m);
        return out;
    }

    static String cap(String v, int max) {
        if (v == null) return "";
        return v.length() > max ? v.substring(0, max) : v;
    }

    public void addMessage(String roomId, String author, String text) {
        Message m = new Message();
        m.id = UUID.randomUUID().toString();
        m.roomId = roomId;
        m.author = cap(author, 80);
        m.text = cap(text, 8000);
        m.ts = System.currentTimeMillis();
        messages.add(m);
        // Keep the local log bounded.
        while (messages.size() > 500) messages.remove(0);
        save();
    }

    private static ApprovalPolicy.Entry toEntry(Approval a) {
        ApprovalPolicy.Entry e = new ApprovalPolicy.Entry(
                a.id, a.title, a.detail, a.accountId, a.status, a.ts);
        e.repeats = Math.max(1, a.repeats);
        return e;
    }

    private static Approval fromEntry(ApprovalPolicy.Entry e) {
        Approval a = new Approval();
        a.id = e.id;
        a.title = e.title;
        a.detail = e.detail;
        a.accountId = e.accountId;
        a.status = e.status;
        a.ts = e.ts;
        a.repeats = Math.max(1, e.repeats);
        return a;
    }

    private List<ApprovalPolicy.Entry> approvalEntries() {
        List<ApprovalPolicy.Entry> out = new ArrayList<>();
        for (Approval a : approvals) out.add(toEntry(a));
        return out;
    }

    private void replaceApprovals(List<ApprovalPolicy.Entry> entries) {
        approvals.clear();
        for (ApprovalPolicy.Entry e : entries) approvals.add(fromEntry(e));
        while (approvals.size() > 200) {
            approvals.remove(approvals.size() - 1);
        }
    }

    /**
     * Single entry point for new approval rows: same account + status +
     * title refreshes the existing row (timestamp + repeat count)
     * instead of stacking duplicates. Expired rows are purged first.
     * Saves immediately.
     */
    public void addApproval(Approval approval) {
        List<ApprovalPolicy.Entry> entries = approvalEntries();
        ApprovalPolicy.purgeExpired(entries, System.currentTimeMillis());
        ApprovalPolicy.addOrUpdate(entries, toEntry(approval));
        replaceApprovals(entries);
        save();
    }

    /** Dedupe + expiry cleanup over stored rows. Returns rows removed. */
    public int migrateApprovals(long now) {
        List<ApprovalPolicy.Entry> entries = approvalEntries();
        int removed = ApprovalPolicy.migrate(entries, now);
        if (removed > 0) replaceApprovals(entries);
        return removed;
    }

    /** Removes one approval row by id. Returns true when removed. */
    public boolean removeApproval(String id) {
        boolean removed = approvals.removeIf(a -> a.id != null
                && a.id.equals(id));
        if (removed) save();
        return removed;
    }

    /** Clears every approval row (nothing else). Returns rows removed. */
    public int clearApprovals() {
        int n = approvals.size();
        if (n > 0) {
            approvals.clear();
            save();
        }
        return n;
    }

    private void load() {
        // Every list: one broken JSON item is skipped, the rest load
        // (M17); counts and text lengths are capped (S8/M18).
        try {
            JSONArray arr = new JSONArray(prefs.getString("rooms", "[]"));
            for (int i = 0; i < arr.length() && rooms.size() < 50; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Room r = new Room();
                    r.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
                    r.name = cap(o.optString("name", "Ruangan"), 80);
                    r.division = cap(o.optString("division", ""), 80);
                    JSONArray members = o.optJSONArray("members");
                    if (members != null) {
                        for (int j = 0; j < members.length()
                                && r.memberIds.size() < 50; j++) {
                            String id = cap(members.optString(j), 80);
                            if (!id.isEmpty()) r.memberIds.add(id);
                        }
                    }
                    rooms.add(r);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("messages", "[]"));
            for (int i = 0; i < arr.length() && messages.size() < 500; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Message m = new Message();
                    m.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
                    m.roomId = cap(o.optString("roomId", "main"), 80);
                    m.author = cap(o.optString("author", "Saya"), 80);
                    m.text = cap(o.optString("text", ""), 8000);
                    m.ts = o.optLong("ts", 0);
                    messages.add(m);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("polls", "[]"));
            for (int i = 0; i < arr.length() && polls.size() < 100; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Poll poll = new Poll();
                    poll.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
                    poll.roomId = cap(o.optString("roomId", "main"), 80);
                    poll.question = cap(o.optString("question", ""), 500);
                    poll.ts = o.optLong("ts", 0);
                    JSONArray opts = o.optJSONArray("options");
                    if (opts != null) {
                        for (int j = 0; j < opts.length()
                                && poll.options.size() < 20; j++) {
                            poll.options.add(cap(opts.optString(j), 200));
                        }
                    }
                    JSONObject votes = o.optJSONObject("votes");
                    if (votes != null) {
                        java.util.Iterator<String> keys = votes.keys();
                        while (keys.hasNext() && poll.votes.size() < 100) {
                            String k = keys.next();
                            int idx = votes.optInt(k, 0);
                            if (idx >= 0 && idx < Math.max(1, poll.options.size())) {
                                poll.votes.put(cap(k, 80), idx);
                            }
                        }
                    }
                    polls.add(poll);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("approvals", "[]"));
            for (int i = 0; i < arr.length() && approvals.size() < 200; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Approval a = new Approval();
                    a.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
                    a.title = cap(o.optString("title", ""), 300);
                    a.detail = cap(o.optString("detail", ""), 2000);
                    a.accountId = cap(o.optString("accountId", ""), 80);
                    String st = o.optString("status", "menunggu");
                    a.status = ("disetujui".equals(st) || "ditolak".equals(st))
                            ? st : "menunggu";
                    a.ts = o.optLong("ts", 0);
                    a.repeats = Math.max(1, o.optInt("repeats", 1));
                    approvals.add(a);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("stock", "[]"));
            for (int i = 0; i < arr.length() && stock.size() < 500; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Stock st = new Stock();
                    st.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
                    st.title = cap(o.optString("title", ""), 300);
                    String status = o.optString("status", "menunggu");
                    st.status = ("acc".equals(status) || "tayang".equals(status))
                            ? status : "menunggu";
                    st.accountId = cap(o.optString("accountId", ""), 80);
                    st.ts = o.optLong("ts", 0);
                    stock.add(st);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(prefs.getString("skills", "[]"));
            for (int i = 0; i < arr.length() && skills.size() < 200; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Skill sk = new Skill();
                    sk.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
                    sk.title = cap(o.optString("title", ""), 200);
                    sk.body = cap(o.optString("body", ""), 8000);
                    sk.category = cap(o.optString("category", ""), 80);
                    skills.add(sk);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
    }

    public String exportJson() throws Exception {
        JSONObject root = new JSONObject();
        root.put("rooms", new JSONArray(prefs.getString("rooms", "[]")));
        root.put("messages", new JSONArray(prefs.getString("messages", "[]")));
        root.put("polls", new JSONArray(prefs.getString("polls", "[]")));
        root.put("approvals", new JSONArray(prefs.getString("approvals", "[]")));
        root.put("stock", new JSONArray(prefs.getString("stock", "[]")));
        root.put("skills", new JSONArray(prefs.getString("skills", "[]")));
        return root.toString();
    }

    public void importJson(String json) throws Exception {
        importJson(json, null);
    }

    /** Import team data, remapping backup account ids to local ids
     *  (M7): room members and approval/stock owners that cannot be
     *  mapped are dropped instead of pointing at dead ids. Arrays
     *  are capped and broken items skipped before anything is
     *  written (S8/M17). */
    public void importJson(String json, Map<String, String> idMap)
            throws Exception {
        JSONObject root = new JSONObject(json);
        Map<String, Integer> caps = new HashMap<>();
        caps.put("rooms", 50);
        caps.put("messages", 500);
        caps.put("polls", 100);
        caps.put("approvals", 200);
        caps.put("stock", 500);
        caps.put("skills", 200);
        SharedPreferences.Editor e = prefs.edit();
        for (Map.Entry<String, Integer> entry : caps.entrySet()) {
            JSONArray arr = root.optJSONArray(entry.getKey());
            if (arr == null) continue;
            JSONArray clean = new JSONArray();
            for (int i = 0; i < arr.length()
                    && clean.length() < entry.getValue(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                JSONObject copy = new JSONObject(o.toString());
                // Truncate oversized string fields generically.
                java.util.Iterator<String> keys = copy.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    Object v = copy.opt(k);
                    if (v instanceof String
                            && ((String) v).length() > 8000) {
                        copy.put(k, ((String) v).substring(0, 8000));
                    }
                }
                if (idMap != null && "rooms".equals(entry.getKey())) {
                    JSONArray members = copy.optJSONArray("members");
                    JSONArray mapped = new JSONArray();
                    if (members != null) {
                        for (int j = 0; j < members.length()
                                && mapped.length() < 50; j++) {
                            String local = idMap.get(members.optString(j));
                            if (local != null) mapped.put(local);
                        }
                    }
                    copy.put("members", mapped);
                }
                if (idMap != null && ("approvals".equals(entry.getKey())
                        || "stock".equals(entry.getKey()))) {
                    String local = idMap.get(copy.optString("accountId", ""));
                    copy.put("accountId", local == null ? "" : local);
                }
                clean.put(copy);
            }
            e.putString(entry.getKey(), clean.toString());
        }
        e.apply();
        rooms.clear(); messages.clear(); polls.clear();
        approvals.clear(); stock.clear(); skills.clear();
        load();
        if (migrateApprovals(System.currentTimeMillis()) > 0) {
            save();
        }
        if (rooms.isEmpty()) {
            Room main = new Room();
            main.id = "main";
            main.name = "Muse Talk";
            main.division = "Semua akun";
            rooms.add(main);
            save();
        }
    }

    public void save() {
        try {
            JSONArray roomsArr = new JSONArray();
            for (Room r : rooms) {
                JSONObject o = new JSONObject();
                o.put("id", r.id); o.put("name", r.name); o.put("division", r.division);
                JSONArray members = new JSONArray();
                for (String id : r.memberIds) members.put(id);
                o.put("members", members);
                roomsArr.put(o);
            }
            JSONArray msgArr = new JSONArray();
            for (Message m : messages) {
                JSONObject o = new JSONObject();
                o.put("id", m.id); o.put("roomId", m.roomId);
                o.put("author", m.author); o.put("text", m.text); o.put("ts", m.ts);
                msgArr.put(o);
            }
            JSONArray pollArr = new JSONArray();
            for (Poll p : polls) {
                JSONObject o = new JSONObject();
                o.put("id", p.id); o.put("roomId", p.roomId);
                o.put("question", p.question); o.put("ts", p.ts);
                JSONArray opts = new JSONArray();
                for (String opt : p.options) opts.put(opt);
                o.put("options", opts);
                JSONObject votes = new JSONObject();
                for (Map.Entry<String, Integer> e : p.votes.entrySet()) {
                    votes.put(e.getKey(), e.getValue());
                }
                o.put("votes", votes);
                pollArr.put(o);
            }
            JSONArray apprArr = new JSONArray();
            for (Approval a : approvals) {
                JSONObject o = new JSONObject();
                o.put("id", a.id); o.put("title", a.title); o.put("detail", a.detail);
                o.put("accountId", a.accountId); o.put("status", a.status); o.put("ts", a.ts);
                o.put("repeats", Math.max(1, a.repeats));
                apprArr.put(o);
            }
            JSONArray stockArr = new JSONArray();
            for (Stock s : stock) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("title", s.title); o.put("status", s.status);
                o.put("accountId", s.accountId); o.put("ts", s.ts);
                stockArr.put(o);
            }
            JSONArray skillArr = new JSONArray();
            for (Skill s : skills) {
                JSONObject o = new JSONObject();
                o.put("id", s.id); o.put("title", s.title);
                o.put("body", s.body); o.put("category", s.category);
                skillArr.put(o);
            }
            prefs.edit()
                    .putString("rooms", roomsArr.toString())
                    .putString("messages", msgArr.toString())
                    .putString("polls", pollArr.toString())
                    .putString("approvals", apprArr.toString())
                    .putString("stock", stockArr.toString())
                    .putString("skills", skillArr.toString())
                    .apply();
        } catch (Exception ignored) { }
    }
}
