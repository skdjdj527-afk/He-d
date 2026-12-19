package net.umbra.spearpvp;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.umbra.spearpvp.mixin.MinecraftAccessor;
import net.umbra.spearpvp.mixin.MultiPlayerGameModeAccessor;

/**
 * Two ways to lunge (the spear must be in the hotbar, no empty slot needed):
 *
 * FAST (key G): switch, hit and switch back all inside ONE tick, every setting ignored.
 *
 * CUSTOM (key X): every step has its own setting:
 *   wait(switchDelay) -> SWITCH -> wait(hitDelay) -> [wait for attack bar >= chargePercent]
 *   -> HIT -> wait(restoreDelay) -> SWITCH BACK
 */
public final class SpearLunger {
    private static final int HOTBAR = 9;
    private static final int MIN_FOOD = 6;          // Lunge needs at least 6 hunger points
    private static final int MAX_CHARGE_WAIT = 200; // never wait more than 10 s for the bar

    private static final int STEP_SWITCH = 0;
    private static final int STEP_HIT = 1;
    private static final int STEP_RESTORE = 2;

    // custom mode state
    private static boolean running;
    private static int step;
    private static int wait;
    private static int original;
    private static int target;
    private static int chargeWaited;

    // debug
    private static String lastDebug = "";
    private static long lastDebugTime = -100;

    private SpearLunger() {}

    public static void reset() {
        running = false;
        step = STEP_SWITCH;
        wait = 0;
        chargeWaited = 0;
    }

    public static void tick(Minecraft mc, boolean fastWant, boolean customWant) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || p.isDeadOrDying()) {
            abortAndRestore(mc);
            return;
        }

        if (!running) {
            if (customWant) {
                if (!begin(mc, p)) return;
                if (wait > 0) return; // switch delay > 0: first step runs on a later tick
            } else if (fastWant) {
                fastLunge(mc, p);
                return;
            } else {
                return;
            }
        } else {
            // The player changed slot by hand between ticks: stop, don't fight them.
            int expected = (step == STEP_SWITCH) ? original : target;
            if (p.getInventory().getSelectedSlot() != expected) {
                debug(mc, "stopped: you changed the slot");
                reset();
                return;
            }
        }

        for (int guard = 0; running && guard < 16; guard++) {
            if (wait > 0) {
                wait--;
                if (wait > 0) return;
            }
            if (runStep(mc, p)) return; // true = come back next tick
            if (wait > 0) return;
        }
    }

    // ---------------------------------------------------------------- FAST

    private static void fastLunge(Minecraft mc, LocalPlayer p) {
        String why = blockReason(p);
        if (why != null) {
            debug(mc, "fast: " + why);
            return;
        }
        int best = findBestSlot(mc, p.getInventory());
        if (best < 0) {
            debug(mc, "fast: no Lunge spear in hotbar");
            return;
        }

        Inventory inv = p.getInventory();
        int originalSlot = inv.getSelectedSlot();
        if (best != originalSlot) {
            selectSlot(mc, inv, best);
        }
        boolean ok = false;
        try {
            ok = attack(mc);
        } finally {
            if (best != originalSlot) {
                selectSlot(mc, inv, originalSlot); // always go back
            }
        }
        debug(mc, "fast: slot " + (best + 1) + " hit sent, result=" + ok);
    }

    // -------------------------------------------------------------- CUSTOM

    private static boolean begin(Minecraft mc, LocalPlayer p) {
        String why = blockReason(p);
        if (why != null) {
            debug(mc, "custom: " + why);
            return false;
        }
        Inventory inv = p.getInventory();
        int best = findBestSlot(mc, inv);
        if (best < 0) {
            debug(mc, "custom: no Lunge spear in hotbar");
            return false;
        }

        original = inv.getSelectedSlot();
        target = best;
        step = STEP_SWITCH;
        wait = Config.switchDelay;
        chargeWaited = 0;
        running = true;
        debug(mc, "custom: start, spear in slot " + (best + 1));
        return true;
    }

    /** @return true if we must wait for the next tick before running the next step. */
    private static boolean runStep(Minecraft mc, LocalPlayer p) {
        Inventory inv = p.getInventory();
        switch (step) {
            case STEP_SWITCH -> {
                if (target != original) {
                    selectSlot(mc, inv, target);
                }
                debug(mc, "custom: switched to slot " + (target + 1));
                step = STEP_HIT;
                wait = Config.hitDelay;
                return false;
            }
            case STEP_HIT -> {
                String why = blockReason(p);
                if (why != null || lungeLevel(mc, inv.getItem(inv.getSelectedSlot())) <= 0) {
                    debug(mc, "custom: cancelled, " + (why != null ? why : "spear not in hand"));
                    step = STEP_RESTORE;
                    wait = 0;
                    return false;
                }
                float bar = p.getAttackStrengthScale(0.0F);
                if (Config.chargePercent > 0
                        && chargeWaited < MAX_CHARGE_WAIT
                        && bar < Config.chargePercent / 100.0F) {
                    chargeWaited++;
                    debug(mc, "custom: waiting bar " + Math.round(bar * 100) + "% / " + Config.chargePercent + "%");
                    return true;
                }
                boolean ok = attack(mc);
                debug(mc, "custom: hit sent, bar " + Math.round(bar * 100) + "%, result=" + ok);
                step = STEP_RESTORE;
                wait = Config.restoreDelay;
                return false;
            }
            default -> {
                if (inv.getSelectedSlot() != original) {
                    selectSlot(mc, inv, original);
                }
                debug(mc, "custom: switched back to slot " + (original + 1));
                reset();
                return false;
            }
        }
    }

    private static void abortAndRestore(Minecraft mc) {
        if (running && mc.player != null && mc.gameMode != null) {
            Inventory inv = mc.player.getInventory();
            if (step != STEP_SWITCH && inv.getSelectedSlot() == target && original != target) {
                selectSlot(mc, inv, original);
            }
        }
        reset();
    }

    // ------------------------------------------------------------- helpers

    private static int findBestSlot(Minecraft mc, Inventory inv) {
        int best = -1;
        int bestLevel = 0;
        for (int i = 0; i < HOTBAR; i++) {
            int lvl = lungeLevel(mc, inv.getItem(i));
            if (lvl > bestLevel) { // ties keep the left-most slot
                bestLevel = lvl;
                best = i;
            }
        }
        return best;
    }

    /** Selects the slot and tells the server immediately. */
    private static void selectSlot(Minecraft mc, Inventory inv, int slot) {
        inv.setSelectedSlot(slot);
        ((MultiPlayerGameModeAccessor) (Object) mc.gameMode).umbra$syncSelectedSlot();
    }

    /** Runs the game's own left-click action, ignoring the forced delay after an air swing. */
    private static boolean attack(Minecraft mc) {
        MinecraftAccessor acc = (MinecraftAccessor) (Object) mc;
        acc.umbra$setMissTime(0);
        return acc.umbra$startAttack();
    }

    /** @return null if a lunge is possible, otherwise the reason. */
    private static String blockReason(LocalPlayer p) {
        if (p.getFoodData().getFoodLevel() < MIN_FOOD) return "hunger below 6";
        if (p.isInWater()) return "in water";
        if (p.isFallFlying()) return "flying with elytra";
        return null;
    }

    private static int lungeLevel(Minecraft mc, ItemStack stack) {
        if (stack.isEmpty() || mc.level == null) return 0;
        Holder<Enchantment> lunge = mc.level.registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.LUNGE);
        return EnchantmentHelper.getItemEnchantmentLevel(lunge, stack);
    }

    /** Action-bar message (only when Debug is ON in the settings). */
    private static void debug(Minecraft mc, String msg) {
        if (!Config.debug || mc.player == null || mc.level == null) return;
        long now = mc.level.getGameTime();
        if (msg.equals(lastDebug) && now - lastDebugTime < 20) return;
        lastDebug = msg;
        lastDebugTime = now;
        mc.player.displayClientMessage(Component.literal("[Umbra] " + msg), true);
    }
}
