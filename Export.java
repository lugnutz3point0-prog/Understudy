import dev.understudy.core.Animator;
import dev.understudy.core.Rig;

import java.io.PrintWriter;
import java.util.LinkedHashMap;
import java.util.Map;

/** Dumps rigs and sample poses as JSON for the texture painter and the preview renderer. */
public final class Export {
    public static void main(String[] args) throws Exception {
        try (PrintWriter w = new PrintWriter(args[0])) {
            w.print("{\"rigs\":{\"understudy\":");
            rig(w, Rig.understudy());
            w.print(",\"mite\":");
            rig(w, Rig.mite());
            w.print("},\"poses\":{");
            Map<String, Animator.Pose> poses = new LinkedHashMap<>();
            poses.put("idle", understudy(i -> i.age = 40));
            poses.put("observe", understudy(i -> { i.age = 120; i.awareness = 1; i.headYaw = 0.7f; }));
            poses.put("stare", understudy(i -> { i.stare = 1; i.awareness = 1; i.age = 50; }));
            poses.put("walk", understudy(i -> { i.limbSpeed = 0.7f; i.limbPhase = 1; }));
            poses.put("stalk", understudy(i -> { i.limbSpeed = 0.5f; i.limbPhase = 1.5f; i.stalk = 1; }));
            poses.put("crouch", understudy(i -> i.crouch = 1));
            poses.put("windup", understudy(i -> i.attack = 0.4f));
            poses.put("strike", understudy(i -> i.attack = 0.6f));
            poses.put("kneel", understudy(i -> i.dying = 30));
            poses.put("dead", understudy(i -> i.dying = 400));
            poses.put("mite", Animator.mite(3, 1, 0.5f, 1));
            for (int f = 0; f < 36; f++) {
                int k = f;
                poses.put("death_" + f, understudy(i -> i.dying = k * 4));
                poses.put("walk_" + f, understudy(i -> {
                    i.limbSpeed = 0.5f; i.stalk = 1;
                    i.limbPhase = k / 36f * (float) (2 * Math.PI / 0.4); i.age = k * 2;
                }));
            }
            boolean first = true;
            for (var e : poses.entrySet()) {
                w.print((first ? "" : ",") + "\"" + e.getKey() + "\":{");
                first = false;
                boolean f2 = true;
                for (var b : e.getValue().all().entrySet()) {
                    float[] o = b.getValue();
                    w.print((f2 ? "" : ",") + "\"" + b.getKey() + "\":[" + o[0] + "," + o[1] + "," + o[2] + ","
                            + o[3] + "," + o[4] + "," + o[5] + "]");
                    f2 = false;
                }
                w.print("}");
            }
            w.print("}}");
        }
    }

    private interface Setup { void apply(Animator.Input in); }

    private static Animator.Pose understudy(Setup s) {
        Animator.Input in = new Animator.Input();
        s.apply(in);
        return Animator.understudy(in);
    }

    private static void rig(PrintWriter w, Rig r) {
        w.print("{\"tw\":" + r.texWidth + ",\"th\":" + r.texHeight + ",\"bones\":[");
        boolean first = true;
        for (Rig.Bone b : r.bones.values()) {
            w.print((first ? "" : ",") + "{\"name\":\"" + b.name + "\",\"parent\":"
                    + (b.parent == null ? "null" : "\"" + b.parent + "\"")
                    + ",\"pivot\":[" + b.px + "," + b.py + "," + b.pz + "],\"rot\":[" + b.rx + "," + b.ry + "," + b.rz
                    + "],\"boxes\":[");
            first = false;
            boolean f2 = true;
            for (Rig.Box x : b.boxes) {
                w.print((f2 ? "" : ",") + "[" + x.x() + "," + x.y() + "," + x.z() + "," + x.w() + "," + x.h() + ","
                        + x.d() + "," + x.u() + "," + x.v() + ",\"" + x.skin() + "\"]");
                f2 = false;
            }
            w.print("]}");
        }
        w.print("]}");
    }
}
