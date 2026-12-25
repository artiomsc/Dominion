package dev.dominion;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;

/** Client-side arm poses. Negative xRot raises an arm forward. */
public final class Animations {
    private record Playing(int animation, long start) {}
    private static final Map<Integer, Playing> ACTIVE = new HashMap<>();
    private static final int[] DURATION = {1200, 1300, 2400, 900, 900}; // milliseconds

    public static void start(int entity, int animation) {
        if (animation >= 0 && animation < DURATION.length) {
            ACTIVE.put(entity, new Playing(animation, System.currentTimeMillis()));
        }
    }

    public static void apply(int entity, ModelPart right, ModelPart left) {
        Playing p = ACTIVE.get(entity);
        if (p == null) return;
        float t = (System.currentTimeMillis() - p.start()) / (float) DURATION[p.animation()];
        if (t >= 1) {
            ACTIVE.remove(entity);
            return;
        }
        float w = Math.min(1, Math.min(t, 1 - t) * 6); // ease in and out
        float wave = (float) Math.sin(t * Math.PI * 14);
        switch (p.animation()) {
            case AnimPayload.BIND -> { // arms spread low, then yank upward
                float lift = t < 0.4f ? -0.4f : -2.6f;
                pose(right, w, lift, 0, 0.6f);
                pose(left, w, lift, 0, -0.6f);
            }
            case AnimPayload.DOMINATE -> { // reach out, then draw the hand back
                pose(right, w, -1.57f + Math.max(0, t - 0.5f) * 1.6f, -0.1f, 0);
                pose(left, w, 0.2f, 0, -0.1f);
            }
            case AnimPayload.SACRIFICE -> { // hands together, slowly rubbing
                float rub = wave * 0.18f;
                pose(right, w, -1.15f + rub, -0.65f, 0);
                pose(left, w, -1.15f - rub, 0.65f, 0);
            }
            case AnimPayload.EXECUTE -> { // one sharp sweep across the body
                pose(right, w, -1.6f, 0.9f - t * 2.2f, 0);
            }
            default -> { // contract broken: hands recoil and shake
                pose(right, w, -0.8f + wave * 0.3f, 0, 0.5f);
                pose(left, w, -0.8f - wave * 0.3f, 0, -0.5f);
            }
        }
    }

    private static void pose(ModelPart arm, float w, float x, float y, float z) {
        arm.xRot += (x - arm.xRot) * w;
        arm.yRot += (y - arm.yRot) * w;
        arm.zRot += (z - arm.zRot) * w;
    }
}
