package dev.jellybox;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Where the music is coming out of. */
public record Output(Type type, BlockPos pos, ResourceKey<Level> dimension) {
    public enum Type { HEADPHONES, RADIO, BOOMBOX }

    static Output headphones() {
        return new Output(Type.HEADPHONES, null, null);
    }

    static Output boombox() {
        return new Output(Type.BOOMBOX, null, null);
    }

    static Output radio(BlockPos pos) {
        return new Output(Type.RADIO, pos, Minecraft.getInstance().level.dimension());
    }
}
