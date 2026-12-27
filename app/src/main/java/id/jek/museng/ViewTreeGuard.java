package id.jek.museng;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Anti-siklus / anti-kedalaman pohon view (v4.1.1).
 *
 * Crash v4.0.4: StackOverflowError di
 * ViewGroup.resetResolvedLayoutDirection — pohon view siklik.
 * Akarnya CardLayout: konstruktor memanggil
 * super.addView(inner, params); ViewGroup.addView(View, LayoutParams)
 * meneruskan secara VIRTUAL ke addView(child, -1, params) yang
 * di-override CardLayout menjadi inner.addView(child, params),
 * jadi inner menambahkan dirinya sendiri (inner > inner > ...).
 *
 * Kelas ini murni (tanpa dependensi Android) supaya logika siklus
 * dan kedalaman bisa dites di JVM dengan node palsu. MainActivity
 * mengadaptasi View menjadi Node dengan cache identitas, jadi
 * siklus asli terdeteksi sebagai node yang sama dikunjungi dua kali.
 */
final class ViewTreeGuard {

    interface Node {
        List<? extends Node> children();

        Node parent();
    }

    static final class Result {
        final int maxDepth;
        final int nodeCount;
        final boolean cycle;

        Result(int maxDepth, int nodeCount, boolean cycle) {
            this.maxDepth = maxDepth;
            this.nodeCount = nodeCount;
            this.cycle = cycle;
        }

        boolean ok(int depthLimit) {
            return !cycle && maxDepth <= depthLimit;
        }
    }

    private ViewTreeGuard() { }

    /**
     * true bila {@code maybeAncestor} adalah {@code node} sendiri atau
     * ancestor-nya. Menambahkan ancestor ke descendant-nya (atau view
     * ke dirinya) membentuk siklus; addView biasa hanya menolak bila
     * child masih berparent, jadi ancestor yang sudah terlepas
     * (parent == null) lolos tanpa guard ini.
     */
    static boolean isAncestorOrSelf(Node maybeAncestor, Node node) {
        if (maybeAncestor == null || node == null) return false;
        Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Node cur = node;
        while (cur != null) {
            if (cur == maybeAncestor) return true;
            if (!seen.add(cur)) return true; // rantai parent sudah siklik
            cur = cur.parent();
        }
        return false;
    }

    /**
     * Inspeksi iteratif (bukan rekursif, jadi aman justru pada pohon
     * siklik/sangat dalam): kedalaman maksimum, jumlah node, dan
     * apakah ada node yang dikunjungi dua kali (siklus / berbagi
     * subtree). Berhenti begitu siklus ketemu.
     */
    static Result inspect(Node root) {
        if (root == null) return new Result(0, 0, false);
        Set<Node> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ArrayDeque<Node> stack = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        stack.push(root);
        depths.push(1);
        int maxDepth = 0;
        int count = 0;
        while (!stack.isEmpty()) {
            Node node = stack.pop();
            int depth = depths.pop();
            if (!seen.add(node)) {
                return new Result(Math.max(maxDepth, depth), count, true);
            }
            count++;
            if (depth > maxDepth) maxDepth = depth;
            List<? extends Node> kids = node.children();
            if (kids != null) {
                for (Node kid : kids) {
                    if (kid != null) {
                        stack.push(kid);
                        depths.push(depth + 1);
                    }
                }
            }
        }
        return new Result(maxDepth, count, false);
    }
}
