package dev.dominion;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** All balance values live here. Cooldowns are in ticks (20 = 1 second). */
public enum Ability {
    FORCE("force", "Force Blast", GLFW.GLFW_KEY_G, Items.IRON_INGOT, 60, 12),
    BIND("bind", "Chain Bind", GLFW.GLFW_KEY_C, Items.DIAMOND, 240, 6),
    DOMINATE("dominate", "Dominate", GLFW.GLFW_KEY_R, Items.GOLD_INGOT, 100, 0),
    CRUSH("crush", "Crush", GLFW.GLFW_KEY_Z, Items.NETHERITE_INGOT, 400, 40),
    CONTRACT("contract", "Blood Contract", GLFW.GLFW_KEY_X, Items.BEACON, 1200, 0);

    public final String id, title;
    public final int key, cooldown;
    public final float damage;
    public final Item unlock;

    Ability(String id, String title, int key, Item unlock, int cooldown, float damage) {
        this.id = id;
        this.title = title;
        this.key = key;
        this.unlock = unlock;
        this.cooldown = cooldown;
        this.damage = damage;
    }
}
