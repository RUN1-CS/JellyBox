package dev.jellybox;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

@Mod(value = "jellybox", dist = Dist.CLIENT)
public class Jellybox {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.ConfigValue<String> URL = B.define("jellyfinUrl", "");
    public static final ModConfigSpec.ConfigValue<String> API_KEY = B.define("apiKey", "");
    public static final ModConfigSpec.ConfigValue<String> FOLDER = B.define("musicFolder", "music");
    private static final ModConfigSpec SPEC = B.build();

    public static final Player PLAYER = new Player();
    private static final KeyMapping OPEN = new KeyMapping("key.jellybox.open",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.jellybox");

    public Jellybox(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(OPEN));

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN.consumeClick()) mc.setScreen(new MusicScreen());
            // Follows the Master and Jukebox/Note Blocks sliders
            PLAYER.volume = mc.options.getSoundSourceVolume(SoundSource.MASTER)
                    * mc.options.getSoundSourceVolume(SoundSource.RECORDS);
            // Keep vanilla music from playing over ours
            if (PLAYER.isActive()) mc.getMusicManager().stopPlaying();
        });
    }
}
