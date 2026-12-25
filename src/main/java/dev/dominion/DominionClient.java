package dev.dominion;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class DominionClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(AnimPayload.TYPE,
                (payload, context) -> Animations.start(payload.entity(), payload.animation()));
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("dominion", "powers"));
        Ability[] all = Ability.values();
        KeyMapping[] keys = new KeyMapping[all.length];
        for (Ability a : all) {
            keys[a.ordinal()] = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                    "key.dominion." + a.id, InputConstants.Type.KEYSYM, a.key, category));
        }
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            for (int i = 0; i < keys.length; i++) {
                boolean pressed = false;
                while (keys[i].consumeClick()) pressed = true;
                if (pressed && client.player != null) ClientPlayNetworking.send(new AbilityPayload(i));
            }
        });
    }
}
