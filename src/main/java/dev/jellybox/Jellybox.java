package dev.jellybox;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;

import java.util.function.Consumer;

/** Blocks and items, loaded on both client and server. */
@Mod("jellybox")
public class Jellybox {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("jellybox");
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("jellybox");

    public static final DeferredBlock<RadioBlock> RADIO = BLOCKS.register("radio", () -> new RadioBlock(
            BlockBehaviour.Properties.of().strength(1f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredItem<BlockItem> RADIO_ITEM = ITEMS.registerSimpleBlockItem(RADIO);
    public static final DeferredItem<Item> BOOMBOX = ITEMS.register("boombox",
            () -> new BoomboxItem(new Item.Properties().stacksTo(1)));

    // Filled in by the client, so the server never loads screen classes
    static Consumer<BlockPos> openRadio = pos -> {};
    static Runnable openBoombox = () -> {};

    public Jellybox(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                e.accept(RADIO_ITEM.get());
                e.accept(BOOMBOX.get());
            }
        });
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var registrar = e.registrar("1").optional()
                    .playToServer(AudioUpload.TYPE, AudioUpload.STREAM_CODEC, Network::handleUpload);
            if (FMLEnvironment.dist != Dist.CLIENT)
                registrar.playToClient(AudioChunk.TYPE, AudioChunk.STREAM_CODEC, (p, c) -> {});
        });
    }

    private static class BoomboxItem extends Item {
        BoomboxItem(Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (level.isClientSide) openBoombox.run();
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }
}
