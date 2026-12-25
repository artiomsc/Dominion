package dev.dominion;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record AnimPayload(int entity, int animation) implements CustomPacketPayload {
    public static final int BIND = 0, DOMINATE = 1, SACRIFICE = 2, EXECUTE = 3, BROKEN = 4;

    public static final Type<AnimPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("dominion", "anim"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AnimPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AnimPayload::entity,
            ByteBufCodecs.VAR_INT, AnimPayload::animation,
            AnimPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
