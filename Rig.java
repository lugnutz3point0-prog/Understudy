package dev.understudy.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Skeleton and box geometry for both creatures, in Minecraft model units (y points down, feet at y=24).
 * The game builds its ModelParts from this and the texture/preview scripts read the same data.
 */
public final class Rig {
    public record Box(float x, float y, float z, int w, int h, int d, int u, int v, String skin) {}

    public static final class Bone {
        public final String name, parent;
        public final float px, py, pz, rx, ry, rz;
        public final List<Box> boxes = new ArrayList<>();

        Bone(String name, String parent, float px, float py, float pz, float rx, float ry, float rz) {
            this.name = name;
            this.parent = parent;
            this.px = px;
            this.py = py;
            this.pz = pz;
            this.rx = rx;
            this.ry = ry;
            this.rz = rz;
        }
    }

    public final int texWidth, texHeight;
    /** In insertion order: parents always come before children. */
    public final Map<String, Bone> bones = new LinkedHashMap<>();
    private int shelfX, shelfY, shelfH;

    private Rig(int texWidth, int texHeight) {
        this.texWidth = texWidth;
        this.texHeight = texHeight;
    }

    private Bone bone(String name, String parent, float px, float py, float pz) {
        return bone(name, parent, px, py, pz, 0, 0, 0);
    }

    private Bone bone(String name, String parent, float px, float py, float pz, float rx, float ry, float rz) {
        Bone b = new Bone(name, parent, px, py, pz, rx, ry, rz);
        bones.put(name, b);
        return b;
    }

    private void box(Bone b, float x, float y, float z, int w, int h, int d, String skin) {
        int tw = 2 * (w + d), th = h + d;
        if (shelfX + tw > texWidth) {
            shelfX = 0;
            shelfY += shelfH;
            shelfH = 0;
        }
        if (shelfY + th > texHeight) throw new IllegalStateException("texture too small for " + b.name);
        b.boxes.add(new Box(x, y, z, w, h, d, shelfX, shelfY, skin));
        shelfX += tw;
        shelfH = Math.max(shelfH, th);
    }

    /** Lowest corner (largest y) of the posed skeleton; {@code feetOnly} ignores everything but the feet. */
    public float lowest(Animator.Pose pose, boolean feetOnly) {
        Map<String, float[]> world = new java.util.HashMap<>(); // 3x3 rotation then translation
        float max = -Float.MAX_VALUE;
        for (Bone b : bones.values()) {
            float[] o = pose.all().getOrDefault(b.name, ZERO);
            double rx = b.rx + o[0], ry = b.ry + o[1], rz = b.rz + o[2];
            float cx = (float) Math.cos(rx), sx = (float) Math.sin(rx), cy = (float) Math.cos(ry),
                    sy = (float) Math.sin(ry), cz = (float) Math.cos(rz), sz = (float) Math.sin(rz);
            // Rz * Ry * Rx, the order ModelPart uses
            float[] m = {cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx,
                    sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx,
                    -sy, cy * sx, cy * cx,
                    b.px + o[3], b.py + o[4], b.pz + o[5]};
            if (b.parent != null) {
                float[] a = world.get(b.parent);
                float[] r = new float[12];
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++)
                        r[i * 3 + j] = a[i * 3] * m[j] + a[i * 3 + 1] * m[3 + j] + a[i * 3 + 2] * m[6 + j];
                    r[9 + i] = a[i * 3] * m[9] + a[i * 3 + 1] * m[10] + a[i * 3 + 2] * m[11] + a[9 + i];
                }
                m = r;
            }
            world.put(b.name, m);
            if (feetOnly && !b.name.startsWith("foot")) continue;
            for (Box x : b.boxes) {
                for (int c = 0; c < 8; c++) {
                    float vx = x.x() + ((c & 1) != 0 ? x.w() : 0), vy = x.y() + ((c & 2) != 0 ? x.h() : 0),
                            vz = x.z() + ((c & 4) != 0 ? x.d() : 0);
                    max = Math.max(max, m[3] * vx + m[4] * vy + m[5] * vz + m[10]);
                }
            }
        }
        return max;
    }

    private static final float[] ZERO = new float[6];

    public static Rig understudy() {
        Rig r = new Rig(128, 128);
        Bone hips = r.bone("hips", null, 0, -0.5f, 0);
        r.box(hips, -3, -2, -1.5f, 6, 4, 3, "dark");

        Bone spine = r.bone("spine", "hips", 0, -1.5f, 0, 0.16f, 0, 0);
        r.box(spine, -2, -7, -1, 4, 7, 2, "spine");
        Bone ribs = r.bone("ribs", "spine", 0, -6.5f, 0, 0.14f, 0, 0);
        r.box(ribs, -3.5f, -7, -2, 7, 7, 4, "ribs");
        Bone chest = r.bone("chest", "ribs", 0, -6.5f, 0, 0.08f, 0, 0);
        r.box(chest, -4.5f, -5, -2.5f, 9, 6, 5, "chest");

        Bone neck = r.bone("neck", "chest", 0, -4.5f, -0.5f, 0.12f, 0, 0);
        r.box(neck, -1, -5, -1, 2, 6, 2, "spine");
        Bone head = r.bone("head", "neck", 0, -4.5f, 0, -0.50f, 0, 0);
        r.box(head, -3, -8, -3.5f, 6, 8, 6, "face");
        Bone jaw = r.bone("jaw", "head", 0, -1.5f, 0.5f);
        r.box(jaw, -2, 0, -3.5f, 4, 2, 4, "jaw");

        for (int side : new int[]{1, -1}) {
            String s = side > 0 ? "L" : "R";
            Bone arm = r.bone("arm" + s, "chest", side * 5.0f, -3.5f, 0, -0.30f, 0, -side * 0.09f);
            r.box(arm, -1, -1, -1, 2, 15, 2, "limb");
            Bone fore = r.bone("fore" + s, "arm" + s, 0, 13.5f, 0, -0.22f, 0, 0);
            r.box(fore, -1, 0, -1, 2, 15, 2, "limb");
            Bone hand = r.bone("hand" + s, "fore" + s, 0, 14.5f, 0, -0.05f, 0, 0);
            r.box(hand, -1.5f, 0, -1, 3, 3, 2, "dark");
            for (int f = 0; f < 3; f++) {
                Bone a = r.bone("fingerA" + s + f, "hand" + s, (f - 1) * 1.1f, 2.8f, 0, -0.10f, 0, (1 - f) * 0.12f);
                r.box(a, -0.5f, 0, -0.5f, 1, 4, 1, "finger");
                Bone b = r.bone("fingerB" + s + f, "fingerA" + s + f, 0, 3.8f, 0, -0.28f, 0, 0);
                r.box(b, -0.5f, 0, -0.5f, 1, 4, 1, "claw");
            }
            Bone leg = r.bone("leg" + s, "hips", side * 2.0f, 1, 0, -0.40f, 0, -side * 0.03f);
            r.box(leg, -1.5f, -0.5f, -1.5f, 3, 13, 3, "limb");
            Bone shin = r.bone("shin" + s, "leg" + s, 0, 12, 0, 0.75f, 0, 0);
            r.box(shin, -1, 0, -1, 2, 13, 2, "limb");
            Bone foot = r.bone("foot" + s, "shin" + s, 0, 12.5f, 0, -0.35f, 0, 0);
            r.box(foot, -1.5f, 0, -4, 3, 2, 5, "dark");
        }
        return r;
    }

    public static Rig mite() {
        Rig r = new Rig(64, 32);
        Bone thorax = r.bone("thorax", null, 0, 21.2f, 0);
        r.box(thorax, -1.5f, -1, -1.5f, 3, 2, 3, "shell");
        Bone head = r.bone("head", "thorax", 0, 0, -1.5f);
        r.box(head, -1, -0.5f, -2, 2, 2, 2, "head");
        Bone abdomen = r.bone("abdomen", "thorax", 0, -0.3f, 1.5f, -0.18f, 0, 0);
        r.box(abdomen, -2, -1.5f, 0, 4, 3, 5, "abdomen");
        for (int side : new int[]{1, -1}) {
            String s = side > 0 ? "L" : "R";
            Bone mandible = r.bone("mandible" + s, "head", side * 0.6f, 0.8f, -1.8f, 0.2f, side * 0.25f, 0);
            r.box(mandible, -0.5f, 0, -2, 1, 1, 2, "leg");
            Bone feeler = r.bone("feeler" + s, "head", side * 0.7f, -0.4f, -1.6f, 0.5f, -side * 0.5f, 0);
            r.box(feeler, 0, 0, -3, 0, 1, 3, "leg");
            for (int i = 0; i < 3; i++) {
                // upper segment reaches out and up, lower segment comes down to the floor
                Bone up = r.bone("legA" + s + i, "thorax", side * 1.4f, 0.3f, (i - 1) * 1.2f,
                        0, side * (1 - i) * 0.55f, -side * 0.45f);
                r.box(up, side > 0 ? 0 : -3, -0.5f, -0.5f, 3, 1, 1, "leg");
                Bone low = r.bone("legB" + s + i, "legA" + s + i, side * 2.8f, 0, 0, 0, 0, side * 1.35f);
                r.box(low, side > 0 ? 0 : -4, -0.5f, -0.5f, 4, 1, 1, "leg");
            }
        }
        return r;
    }
}
