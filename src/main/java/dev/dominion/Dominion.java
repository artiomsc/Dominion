package dev.dominion;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.world.InteractionHand;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class Dominion implements ModInitializer {
    // mob id -> owner id (resets when the server restarts)
    private static final Map<UUID, UUID> THRALLS = new HashMap<>();

    private static final Map<UUID, int[]> READY = new HashMap<>();   // next usable tick
    private record Mark(LivingEntity target, int ends) {}
    private static final Map<UUID, Mark> MARKS = new HashMap<>(); // owner -> sacrifice
    private record Bound(Mob mob, int until) {}
    private static final List<Bound> BOUND = new ArrayList<>();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().register(AbilityPayload.TYPE, AbilityPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AnimPayload.TYPE, AnimPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(AbilityPayload.TYPE,
                (payload, context) -> use(context.player(), payload.ability()));

        // Unlocks are saved as player tags; keep them after death
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                oldPlayer.entityTags().forEach(newPlayer::addTag));

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
            if (!(victim instanceof ServerPlayer p)) return true;
            if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
            Entity attacker = source.getEntity();
            if (attacker != null && p.getUUID().equals(THRALLS.get(attacker.getUUID()))) return false;
            // Any hit breaks the sacrifice contract
            if (amount > 0) {
                Mark mark = MARKS.remove(p.getUUID());
                if (mark != null) {
                    unmark(mark.target());
                    animate(p, AnimPayload.BROKEN);
                    p.sendSystemMessage(Component.literal("You were hit. The contract is broken."));
                }
            }
            return true;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            int now = server.getTickCount();
            Chains.tick(server);
            BOUND.removeIf(b -> now >= b.until() || !b.mob().isAlive());
            for (Bound b : BOUND) {
                b.mob().getNavigation().stop();
                b.mob().setDeltaMovement(0, Math.min(0, b.mob().getDeltaMovement().y), 0);
            }
            if (!MARKS.isEmpty()) tickMarks(server);
            if (!THRALLS.isEmpty()) commandThralls(server);
            if (now % 40 == 0) server.getPlayerList().getPlayers().forEach(Dominion::checkUnlocks);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Chains.clear();
            THRALLS.clear();
            BOUND.clear();
            READY.clear();
            MARKS.values().forEach(m -> unmark(m.target()));
            MARKS.clear();
        });
    }

    private static void checkUnlocks(ServerPlayer p) {
        for (Ability a : Ability.values()) {
            String tag = "dominion." + a.id;
            if (p.entityTags().contains(tag) || !p.getInventory().contains(s -> s.is(a.unlock))) continue;
            p.addTag(tag);
            p.sendSystemMessage(Component.literal("Ability unlocked: " + a.title));
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(),
                    SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1, 0.7f);
        }
    }

    private static void use(ServerPlayer p, int index) {
        if (index < 0 || index >= Ability.values().length || !p.isAlive() || p.isSpectator()) return;
        Ability a = Ability.values()[index];
        if (!p.entityTags().contains("dominion." + a.id)) {
            p.sendSystemMessage(Component.literal(a.title + " is still locked."));
            return;
        }
        int now = p.level().getServer().getTickCount();
        int[] ready = READY.computeIfAbsent(p.getUUID(), k -> new int[Ability.values().length]);
        if (now < ready[index]) {
            p.sendSystemMessage(Component.literal(a.title + ": " + ((ready[index] - now + 19) / 20) + "s left"));
            return;
        }
        ServerLevel world = p.level();
        boolean used = switch (a) {
            case BIND -> bind(p, world, a);
            case DOMINATE -> dominate(p, world);
            case SACRIFICE -> sacrifice(p, world);
        };
        if (used) ready[index] = now + a.cooldown; // a miss costs nothing
    }

    private static Vec3 chest(Entity e) {
        return e.position().add(0, e.getBbHeight() * 0.6, 0);
    }

    private static void glow(LivingEntity e, int ticks) {
        e.addEffect(new MobEffectInstance(MobEffects.GLOWING, ticks));
    }

    private static void sound(ServerLevel world, Entity at, SoundEvent sound, float pitch) {
        world.playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, 1, pitch);
    }

    private static LivingEntity aim(ServerPlayer p, double range) {
        Vec3 start = p.getEyePosition();
        Vec3 end = p.pick(range, 0, false).getLocation(); // stops at walls
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, start, end,
                p.getBoundingBox().expandTowards(end.subtract(start)).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(),
                start.distanceToSqr(end));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    private static boolean bind(ServerPlayer p, ServerLevel world, Ability a) {
        List<Mob> mobs = world.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(10),
                m -> m.isAlive() && !p.getUUID().equals(THRALLS.get(m.getUUID())));
        int count = 0;
        for (Mob m : mobs) {
            if (count == 8) break; // cap to prevent lag
            if (m.getMaxHealth() > 100) continue; // bosses break free
            count++;
            glow(m, 100);
            for (int i = 0; i < 3; i++) {
                double angle = i * Math.PI * 2 / 3;
                Chains.spawn(world, m.position().add(Math.cos(angle) * 2, 0, Math.sin(angle) * 2), chest(m), 100);
            }
            m.hurtServer(world, world.damageSources().playerAttack(p), a.damage);
            BOUND.add(new Bound(m, world.getServer().getTickCount() + 100));
        }
        if (count > 0) animate(p, AnimPayload.BIND);
        if (count > 0) sound(world, p, SoundEvents.ANVIL_LAND, 1.5f);
        return count > 0;
    }

    private static boolean dominate(ServerPlayer p, ServerLevel world) {
        if (!(aim(p, 16) instanceof Mob m)) return false;
        if (m.getHealth() >= p.getHealth()) {
            p.sendSystemMessage(Component.literal("Too strong: its health must be lower than yours."));
            return false;
        }
        animate(p, AnimPayload.DOMINATE);
        THRALLS.put(m.getUUID(), p.getUUID());
        BOUND.removeIf(b -> b.mob() == m);
        m.setTarget(null);
        m.setPersistenceRequired();
        glow(m, 100);
        Chains.spawn(world, chest(p), chest(m), 30);
        world.sendParticles(ParticleTypes.WITCH, m.getX(), m.getY() + 1, m.getZ(), 40, 0.4, 0.6, 0.4, 0);
        sound(world, m, SoundEvents.ANVIL_LAND, 0.6f);
        p.sendSystemMessage(Component.literal(m.getName().getString() + " is now under your control."));
        return true;
    }

    private static boolean sacrifice(ServerPlayer p, ServerLevel world) {
        if (MARKS.containsKey(p.getUUID())) return false;
        LivingEntity t = aim(p, 24);
        if (!(t instanceof Mob)) return false;
        if (minion(p, world, t) == null) {
            p.sendSystemMessage(Component.literal("You need a minion nearby to pay the price."));
            return false;
        }
        MARKS.put(p.getUUID(), new Mark(t, world.getServer().getTickCount() + 300));
        command(world, "team add dom_red");
        command(world, "team modify dom_red color red");
        command(world, "team join dom_red " + t.getStringUUID());
        glow(t, 300);
        Chains.spawnRed(world, p.position().add(0, 1.1, 0), chest(t), 30);
        sound(world, p, SoundEvents.ANVIL_LAND, 0.5f);
        animate(p, AnimPayload.SACRIFICE);
        return true;
    }

    private static Mob minion(ServerPlayer p, ServerLevel world, LivingEntity exclude) {
        for (Map.Entry<UUID, UUID> e : THRALLS.entrySet()) {
            if (e.getValue().equals(p.getUUID()) && world.getEntity(e.getKey()) instanceof Mob m
                    && m != exclude && m.isAlive() && m.distanceTo(p) < 48) return m;
        }
        return null;
    }

    private static void tickMarks(MinecraftServer server) {
        int now = server.getTickCount();
        MARKS.entrySet().removeIf(entry -> {
            Mark mark = entry.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            LivingEntity t = mark.target();
            if (p == null || !t.isAlive() || t.level() != p.level()) {
                unmark(t);
                return true;
            }
            ServerLevel world = p.level();
            int left = mark.ends() - now;
            if (left > 0) {
                if (left % 20 == 0) {
                    command(world, "title " + p.getScoreboardName()
                            + " actionbar {text:\"Sacrifice: " + left / 20 + "s\",color:\"red\"}");
                }
                return false;
            }
            Mob price = minion(p, world, t);
            unmark(t);
            if (price == null) {
                p.sendSystemMessage(Component.literal("No minion left. The contract failed."));
                return true;
            }
            animate(p, AnimPayload.EXECUTE);
            Chains.spawnRed(world, p.position().add(0, 1.1, 0), chest(price), 20);
            for (LivingEntity dead : List.of(t, price)) {
                world.sendParticles(ParticleTypes.CRIT, dead.getX(), dead.getY() + 1, dead.getZ(), 40, 0.4, 0.6, 0.4, 0.4);
                sound(world, dead, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.4f);
                dead.kill(world);
            }
            THRALLS.remove(price.getUUID());
            return true;
        });
    }

    private static void unmark(LivingEntity t) {
        if (!(t.level() instanceof ServerLevel world)) return;
        t.removeEffect(MobEffects.GLOWING);
        command(world, "team leave " + t.getStringUUID());
    }

    private static void command(ServerLevel world, String command) {
        MinecraftServer server = world.getServer();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(world).withSuppressedOutput(), command);
    }

    private static void animate(ServerPlayer p, int animation) {
        AnimPayload payload = new AnimPayload(p.getId(), animation);
        ServerPlayNetworking.send(p, payload);
        PlayerLookup.tracking(p).forEach(other -> {
            if (other != p) ServerPlayNetworking.send(other, payload);
        });
        p.swing(InteractionHand.MAIN_HAND, true); // visible in first person too
    }

    private static void commandThralls(MinecraftServer server) {
        for (Map.Entry<UUID, UUID> e : THRALLS.entrySet()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(e.getValue());
            if (owner == null) continue;
            if (!(owner.level().getEntity(e.getKey()) instanceof Mob m) || !m.isAlive()) continue;

            LivingEntity enemy = owner.getLastHurtMob();
            if (enemy == null || !enemy.isAlive()) enemy = owner.getLastHurtByMob();
            if (enemy != null && enemy.isAlive() && enemy != m
                    && !owner.getUUID().equals(THRALLS.get(enemy.getUUID()))) {
                m.setTarget(enemy);
            } else {
                m.setTarget(null);
                if (server.getTickCount() % 10 == 0 && m.distanceTo(owner) > 4) {
                    m.getNavigation().moveTo(owner, 1.2);
                }
            }
        }
    }
}
