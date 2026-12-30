package dev.jellybox;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class Network {
    static final byte RADIO = 1;
    static final byte BOOMBOX = 2;

    private Network() {
    }

    static void handleUpload(AudioUpload payload, IPayloadContext context) {
        ServerPlayer sender = (ServerPlayer) context.player();
        ServerLevel level = sender.serverLevel();
        String dimension = level.dimension().location().toString();
        Vec3 location;

        if (payload.type() == RADIO) {
            if (!dimension.equals(payload.dimension()) || payload.pos() == null
                    || !payload.sourceKey().equals(dimension + ":" + payload.pos().toShortString())
                    || !level.getBlockState(payload.pos()).is(Jellybox.RADIO.get())) return;
            location = Vec3.atCenterOf(payload.pos());
        } else if (payload.type() == BOOMBOX) {
            if (!payload.sourceKey().equals(sender.getUUID().toString())
                    || !sender.getInventory().contains(new ItemStack(Jellybox.BOOMBOX.get()))) return;
            location = sender.position();
        } else {
            return;
        }

        PacketDistributor.sendToPlayersNear(level, sender, location.x, location.y, location.z, 32,
                new AudioChunk(payload.type(), payload.sourceKey(), dimension, location.x, location.y,
                        location.z, payload.rate(), payload.pcm()));
    }
}
