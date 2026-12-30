package dev.jellybox;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class MusicScreen extends Screen {
    private static boolean remote;
    private static String query = "";

    private List<Track> tracks = List.of();
    private TrackList list;
    private String message = "";
    private int request;

    private final Output output;

    /** A null output keeps whatever is currently playing where it is. */
    public MusicScreen(Output output) {
        super(Component.literal("Jellybox"));
        this.output = output;
    }

    @Override
    protected void init() {
        Player p = JellyboxClient.PLAYER;
        if (output != null) p.setOutput(output);
        else if (!p.hasTrack()) p.setOutput(Output.headphones());
        boolean eq = p.output().type() == Output.Type.BOOMBOX;

        int w = Math.min(320, width - 20), x = (width - w) / 2;
        EditBox search = new EditBox(font, x, 24, w - 170, 20, Component.literal("Search"));
        search.setValue(query);
        search.setResponder(v -> query = v);
        addRenderableWidget(search);
        button("Go", x + w - 166, 24, 30, this::load);
        button("Files", x + w - 132, 24, 50, () -> { remote = false; load(); });
        button("Jellyfin", x + w - 78, 24, 78, () -> { remote = true; load(); });

        list = addRenderableWidget(new TrackList(height - (eq ? 132 : 108)));

        if (eq) {
            int sw = w / 3;
            addRenderableWidget(new EqSlider(x, height - 80, sw - 2, "Low", JellyboxClient.LOW));
            addRenderableWidget(new EqSlider(x + sw, height - 80, sw - 2, "Medium", JellyboxClient.MID));
            addRenderableWidget(new EqSlider(x + sw * 2, height - 80, sw, "High", JellyboxClient.HIGH));
        }

        int bw = w / 5, y = height - 30;
        button("Prev", x, y, bw - 2, () -> p.skip(-1));
        button("Play/Pause", x + bw, y, bw - 2, () -> {
            if (list.getSelected() != null && !p.hasTrack()) list.getSelected().play();
            else p.togglePause();
        });
        button("Stop", x + bw * 2, y, bw - 2, p::stop);
        button("Next", x + bw * 3, y, bw - 2, () -> p.skip(1));
        addRenderableWidget(Button.builder(shuffleLabel(), b -> {
            p.shuffle = !p.shuffle;
            b.setMessage(shuffleLabel());
        }).bounds(x + bw * 4, y, bw, 20).build());
        load();
    }

    private Component shuffleLabel() {
        return Component.literal("Shuffle: " + (JellyboxClient.PLAYER.shuffle ? "on" : "off"));
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(x, y, w, 20).build());
    }

    private void load() {
        int id = ++request; // ignore replies from older searches
        boolean fromServer = remote;
        String q = query;
        message = "Loading...";
        tracks = List.of();
        list.fill();
        CompletableFuture.supplyAsync(() -> {
            try {
                return fromServer ? Library.jellyfin(q) : Library.local(q);
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage());
            }
        }).whenCompleteAsync((result, error) -> {
            if (id != request) return;
            if (error != null) {
                message = error.getCause().getMessage();
                return;
            }
            tracks = result;
            message = result.isEmpty() ? "No tracks found" : "";
            list.fill();
        }, minecraft);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && getFocused() instanceof EditBox) { // Enter
            load();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        g.drawCenteredString(font, message, width / 2, height / 2, 0xAAAAAA);
        g.drawCenteredString(font, font.plainSubstrByWidth(JellyboxClient.PLAYER.status, width - 10),
                width / 2, height - 46, 0x55FF55);
    }

    @Override
    public void removed() {
        JellyboxClient.LOW.save(); // writes the whole config file
    }

    private static class EqSlider extends AbstractSliderButton {
        private final String name;
        private final ModConfigSpec.IntValue setting;

        EqSlider(int x, int y, int w, String name, ModConfigSpec.IntValue setting) {
            super(x, y, w, 20, Component.empty(), (setting.get() + 12) / 24.0);
            this.name = name;
            this.setting = setting;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int db = setting.get();
            setMessage(Component.literal(name + ": " + (db > 0 ? "+" : "") + db + " dB"));
        }

        @Override
        protected void applyValue() {
            setting.set((int) Math.round(value * 24) - 12);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private class TrackList extends ObjectSelectionList<TrackList.Row> {
        TrackList(int h) {
            super(MusicScreen.this.minecraft, MusicScreen.this.width, h, 50, 14);
        }

        void fill() {
            clearEntries();
            for (int i = 0; i < tracks.size(); i++) addEntry(new Row(i));
            setScrollAmount(0);
        }

        @Override
        public int getRowWidth() {
            return Math.min(300, width - 30);
        }

        class Row extends ObjectSelectionList.Entry<Row> {
            private final int i;

            Row(int i) {
                this.i = i;
            }

            void play() {
                JellyboxClient.PLAYER.play(tracks, i);
            }

            @Override
            public void render(GuiGraphics g, int index, int top, int left, int w, int h,
                               int mx, int my, boolean hover, float partial) {
                g.drawString(font, font.plainSubstrByWidth(tracks.get(i).name(), w - 6),
                        left + 2, top + 1, 0xFFFFFF);
            }

            @Override
            public boolean mouseClicked(double mx, double my, int button) {
                TrackList.this.setSelected(this);
                play();
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(tracks.get(i).name());
            }
        }
    }
}
