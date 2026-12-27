package id.jek.museng;

import java.util.ArrayList;
import java.util.List;

/**
 * JVM harness for ViewTreeGuard (v4.1.1, crash pohon view v4.0.4).
 * Run: javac -encoding UTF-8 -d /tmp/vtg-test \
 *        app/src/main/java/id/jek/museng/ViewTreeGuard.java \
 *        tests/ViewTreeGuardTest.java \
 *      && java -cp /tmp/vtg-test id.jek.museng.ViewTreeGuardTest
 *
 * Mensimulasikan pola pohon My Muses dengan node palsu:
 * rootFrame > (wallpaper, webHost, root > (content, bottomNav)),
 * render mengganti isi content, bubble panel buka-tutup, wallpaper
 * diganti — kedalaman dan child count harus tetap, dan siklus
 * inner > inner ala CardLayout lama harus terdeteksi.
 */
public class ViewTreeGuardTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    static final class Fake implements ViewTreeGuard.Node {
        final String name;
        Fake parent;
        final List<Fake> kids = new ArrayList<>();

        Fake(String name) { this.name = name; }

        /** addView polos ala Android: menolak child berparent saja. */
        void add(Fake child) {
            if (child.parent != null) {
                throw new IllegalStateException("child already has parent");
            }
            child.parent = this;
            kids.add(child);
        }

        void remove(Fake child) {
            kids.remove(child);
            if (child.parent == this) child.parent = null;
        }

        void removeAll() {
            for (Fake k : kids) k.parent = null;
            kids.clear();
        }

        /** attach() ala MainActivity: tolak ancestor/self, lepas parent lama. */
        boolean attach(Fake child) {
            if (ViewTreeGuard.isAncestorOrSelf(child, this)) return false;
            if (child.parent == this) return true;
            if (child.parent != null) child.parent.remove(child);
            add(child);
            return true;
        }

        @Override
        public List<Fake> children() { return kids; }

        @Override
        public Fake parent() { return parent; }
    }

    static Fake card() {
        // CardLayout sesudah perbaikan: card > inner > isi.
        Fake card = new Fake("card");
        Fake inner = new Fake("inner");
        card.add(inner);
        inner.add(new Fake("row"));
        return card;
    }

    public static void main(String[] args) {
        // 1) Siklus persis crash v4.0.4: inner menambahkan dirinya.
        Fake inner = new Fake("inner");
        inner.add(inner); // parent null saat itu, addView polos lolos
        ViewTreeGuard.Result cyc = ViewTreeGuard.inspect(inner);
        check("siklus inner>inner terdeteksi", cyc.cycle && !cyc.ok(64));
        check("isAncestorOrSelf(self) true",
                ViewTreeGuard.isAncestorOrSelf(inner, inner));

        // 2) Kartu sehat tidak siklik, kedalaman wajar.
        ViewTreeGuard.Result healthy = ViewTreeGuard.inspect(card());
        check("kartu sehat ok", healthy.ok(64) && healthy.maxDepth == 3);

        // 3) attach menolak ancestor yang sudah terlepas (parent null)
        //    dan menolak diri sendiri; menerima child normal dan
        //    memindahkan child berparent lain.
        Fake root = new Fake("root");
        Fake content = new Fake("content");
        Fake screen = new Fake("screen");
        root.add(content);
        content.add(screen);
        check("attach ancestor ditolak", !screen.attach(root));
        check("attach diri sendiri ditolak", !content.attach(content));
        Fake webHost = new Fake("webHost");
        root.add(webHost);
        Fake wv = new Fake("wv");
        check("attach wv ke webHost", webHost.attach(wv));
        check("attach wv pindah ke screen", screen.attach(wv)
                && wv.parent == screen && webHost.kids.isEmpty());
        check("attach idempoten parent sama", screen.attach(wv)
                && screen.kids.size() == 1);

        // 4) Render 200x: isi content diganti, kedalaman tetap.
        Fake rootFrame = new Fake("rootFrame");
        Fake wallpaper = new Fake("wallpaper");
        Fake host = new Fake("webHost");
        Fake rootLinear = new Fake("root");
        Fake cont = new Fake("content");
        Fake nav = new Fake("bottomNav");
        rootFrame.add(wallpaper);
        rootFrame.add(host);
        rootFrame.add(rootLinear);
        rootLinear.add(cont);
        rootLinear.add(nav);
        int depth0 = -1;
        for (int i = 0; i < 200; i++) {
            cont.removeAll();
            Fake scr = new Fake("screen");
            scr.add(card());
            scr.add(card());
            cont.attach(scr);
            ViewTreeGuard.Result r = ViewTreeGuard.inspect(rootFrame);
            if (depth0 < 0) depth0 = r.maxDepth;
            if (!r.ok(64) || r.maxDepth != depth0
                    || cont.kids.size() != 1 || rootFrame.kids.size() != 3) {
                throw new AssertionError("FAIL render iterasi " + i
                        + " depth=" + r.maxDepth + " cycle=" + r.cycle);
            }
        }
        check("render 200x kedalaman tetap " + depth0, true);

        // 5) Bubble panel buka-tutup 50x + wallpaper ganti 50x.
        Fake wm = new Fake("windowManager");
        Fake bubble = new Fake("bubble");
        wm.add(bubble);
        for (int i = 0; i < 50; i++) {
            Fake panel = new Fake("panel");
            panel.add(new Fake("col"));
            wm.attach(panel);
            wm.remove(panel);
            rootFrame.remove(wallpaper);
            wallpaper = new Fake("wallpaper");
            // wallpaper selalu di indeks 0 secara konsep; di sini
            // cukup pastikan child count rootFrame tidak bertambah.
            rootFrame.attach(wallpaper);
            if (wm.kids.size() != 1 || rootFrame.kids.size() != 3) {
                throw new AssertionError("FAIL bubble/wallpaper iterasi " + i);
            }
        }
        check("bubble 50x + wallpaper 50x child count tetap", true);
        check("pohon akhir sehat", ViewTreeGuard.inspect(rootFrame).ok(64));

        // 6) Rantai sangat dalam terdeteksi tanpa rekursi (iteratif).
        Fake head = new Fake("n0");
        Fake cur = head;
        for (int i = 1; i < 500; i++) {
            Fake next = new Fake("n" + i);
            cur.add(next);
            cur = next;
        }
        ViewTreeGuard.Result deep = ViewTreeGuard.inspect(head);
        check("rantai 500 kedalaman terdeteksi", deep.maxDepth == 500
                && !deep.cycle && !deep.ok(64));

        System.out.println("VIEW_TREE_GUARD_OK " + passed + " checks");
    }
}
