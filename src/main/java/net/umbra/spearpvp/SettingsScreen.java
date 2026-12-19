package net.umbra.spearpvp;

import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

public class SettingsScreen extends Screen {
    private final Screen parent;

    public SettingsScreen(Screen parent) {
        super(Component.literal("Umbra Spear PvP"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int w = 240;
        int x = this.width / 2 - w / 2;
        int y = this.height / 2 - 74;
        int step = 24;

        this.addRenderableWidget(new ValueSlider(x, y, w, 20, "Switch delay", Config.MAX_TICKS, false,
                () -> Config.switchDelay, v -> Config.switchDelay = v));
        this.addRenderableWidget(new ValueSlider(x, y + step, w, 20, "Hit delay", Config.MAX_TICKS, false,
                () -> Config.hitDelay, v -> Config.hitDelay = v));
        this.addRenderableWidget(new ValueSlider(x, y + step * 2, w, 20, "Switch-back delay", Config.MAX_TICKS, false,
                () -> Config.restoreDelay, v -> Config.restoreDelay = v));
        this.addRenderableWidget(new ValueSlider(x, y + step * 3, w, 20, "Attack bar charge", 100, true,
                () -> Config.chargePercent, v -> Config.chargePercent = v));
        this.addRenderableWidget(Button.builder(Component.literal(debugLabel()), b -> {
                    Config.debug = !Config.debug;
                    b.setMessage(Component.literal(debugLabel()));
                })
                .bounds(x, y + step * 4 + 4, w, 20)
                .build());
        this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> this.onClose())
                .bounds(x, y + step * 5 + 8, w, 20)
                .build());
    }

    private static String debugLabel() {
        return "Debug messages: " + (Config.debug ? "ON" : "OFF");
    }

    @Override
    public void onClose() {
        Config.save();
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    /** Integer slider from 0 to max (ticks, or percent). */
    private static class ValueSlider extends AbstractSliderButton {
        private final String label;
        private final int max;
        private final boolean percent;
        private final IntConsumer setter;

        ValueSlider(int x, int y, int width, int height, String label, int max, boolean percent,
                    IntSupplier getter, IntConsumer setter) {
            super(x, y, width, height, Component.empty(), getter.getAsInt() / (double) max);
            this.label = label;
            this.max = max;
            this.percent = percent;
            this.setter = setter;
            this.updateMessage();
        }

        private int current() {
            return Config.clamp((int) Math.round(this.value * this.max), this.max);
        }

        @Override
        protected void updateMessage() {
            int v = current();
            String text;
            if (percent) {
                text = label + ": " + (v == 0 ? "off" : v + "%");
            } else {
                text = label + ": " + v + " tick" + (v == 1 ? "" : "s")
                        + (v == 0 ? "" : " (" + String.format("%.2f", v * 0.05) + " s)");
            }
            this.setMessage(Component.literal(text));
        }

        @Override
        protected void applyValue() {
            this.setter.accept(current());
        }
    }
}
