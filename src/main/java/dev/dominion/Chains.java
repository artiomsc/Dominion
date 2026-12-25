package dev.dominion;

import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Temporary chains made of real chain block models (block display entities). */
public final class Chains {
    private record Chain(ServerLevel level, String tag, int expires) {}

    private static final List<Chain> ACTIVE = new ArrayList<>();
    private static int next;

    public static void spawn(ServerLevel level, Vec3 from, Vec3 to, int ticks) {
        Vec3 diff = to.subtract(from);
        double length = Math.min(diff.length(), 24);
        if (length < 0.1) return;
        Vec3 dir = diff.normalize();
        Quaternionf q = new Quaternionf().rotationTo(0, 1, 0, (float) dir.x, (float) dir.y, (float) dir.z);
        Vector3f t = q.transform(new Vector3f(-0.5f, 0, -0.5f));
        String tag = "dc_" + System.currentTimeMillis() + "_" + next++;
        for (int i = 0; i < length; i++) {
            Vec3 at = from.add(dir.scale(i));
            run(level, String.format(Locale.ROOT,
                    "summon minecraft:block_display %.3f %.3f %.3f {Tags:[\"dom_chain\",\"%s\"],"
                    + "block_state:{Name:\"minecraft:iron_chain\"},transformation:{"
                    + "translation:[%.4ff,%.4ff,%.4ff],scale:[1f,%.4ff,1f],"
                    + "left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],right_rotation:[0f,0f,0f,1f]}}",
                    at.x, at.y, at.z, tag, t.x, t.y, t.z, Math.min(1, length - i), q.x, q.y, q.z, q.w));
        }
        ACTIVE.add(new Chain(level, tag, level.getServer().getTickCount() + ticks));
    }

    /** A thin red chain built from links that alternate by 90 degrees. */
    public static void spawnRed(ServerLevel level, Vec3 from, Vec3 to, int ticks) {
        Vec3 diff = to.subtract(from);
        double length = Math.min(diff.length(), 24);
        if (length < 0.1) return;
        Vec3 dir = diff.normalize();
        String tag = "dc_" + System.currentTimeMillis() + "_" + next++;
        Quaternionf base = new Quaternionf().rotationTo(0, 1, 0, (float) dir.x, (float) dir.y, (float) dir.z);
        int i = 0;
        for (double d = 0; d < length; d += 0.28, i++) {
            Quaternionf q = new Quaternionf(base).rotateY(i % 2 == 0 ? 0 : (float) (Math.PI / 2));
            Vector3f t = q.transform(new Vector3f(-0.09f, 0, -0.025f));
            Vec3 at = from.add(dir.scale(d));
            run(level, String.format(Locale.ROOT,
                    "summon minecraft:block_display %.3f %.3f %.3f {Tags:[\"dom_chain\",\"%s\"],"
                    + "brightness:{block:15,sky:15},block_state:{Name:\"minecraft:red_concrete\"},transformation:{"
                    + "translation:[%.4ff,%.4ff,%.4ff],scale:[0.18f,0.32f,0.05f],"
                    + "left_rotation:[%.4ff,%.4ff,%.4ff,%.4ff],right_rotation:[0f,0f,0f,1f]}}",
                    at.x, at.y, at.z, tag, t.x, t.y, t.z, q.x, q.y, q.z, q.w));
        }
        ACTIVE.add(new Chain(level, tag, level.getServer().getTickCount() + ticks));
    }

    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        ACTIVE.removeIf(c -> {
            if (server.getTickCount() < c.expires()) return false;
            remove(c);
            return true;
        });
    }

    public static void clear() {
        ACTIVE.forEach(Chains::remove);
        ACTIVE.clear();
    }

    private static void remove(Chain c) {
        run(c.level(), "kill @e[type=minecraft:block_display,tag=" + c.tag() + "]");
    }

    private static void run(ServerLevel level, String command) {
        MinecraftServer server = level.getServer();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withSuppressedOutput(), command);
    }
}
