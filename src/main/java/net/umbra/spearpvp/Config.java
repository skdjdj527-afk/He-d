package net.umbra.spearpvp;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Config file: config/umbra-spear-pvp.properties. Every setting is separate. */
public final class Config {
    public static final int MAX_TICKS = 100;

    /** Ticks to wait before switching to the spear. */
    public static int switchDelay = 0;
    /** Ticks to wait after switching and before the hit. */
    public static int hitDelay = 0;
    /** Ticks to wait after the hit and before switching back. */
    public static int restoreDelay = 0;
    /** Minimum attack-bar charge (0-100 %) needed before the hit. 0 = don't wait for the bar. */
    public static int chargePercent = 0;
    /** Shows on the action bar what the mod is doing (to find out why a lunge does not happen). */
    public static boolean debug = false;

    private Config() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("umbra-spear-pvp.properties");
    }

    public static int clamp(int v, int max) {
        return Math.max(0, Math.min(max, v));
    }

    private static int read(Properties p, String key, int max) {
        try {
            return clamp(Integer.parseInt(p.getProperty(key, "0").trim()), max);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static void load() {
        Path f = file();
        if (!Files.exists(f)) {
            save();
            return;
        }
        try (InputStream in = Files.newInputStream(f)) {
            Properties p = new Properties();
            p.load(in);
            switchDelay = read(p, "switch_delay_ticks", MAX_TICKS);
            hitDelay = read(p, "hit_delay_ticks", MAX_TICKS);
            restoreDelay = read(p, "restore_delay_ticks", MAX_TICKS);
            chargePercent = read(p, "attack_charge_percent", 100);
            debug = "true".equalsIgnoreCase(p.getProperty("debug", "false").trim());
        } catch (IOException e) {
            UmbraSpearClient.LOGGER.warn("Could not read config, using defaults", e);
        }
    }

    public static void save() {
        Properties p = new Properties();
        p.setProperty("switch_delay_ticks", String.valueOf(clamp(switchDelay, MAX_TICKS)));
        p.setProperty("hit_delay_ticks", String.valueOf(clamp(hitDelay, MAX_TICKS)));
        p.setProperty("restore_delay_ticks", String.valueOf(clamp(restoreDelay, MAX_TICKS)));
        p.setProperty("attack_charge_percent", String.valueOf(clamp(chargePercent, 100)));
        p.setProperty("debug", String.valueOf(debug));
        try (OutputStream out = Files.newOutputStream(file())) {
            p.store(out, "Umbra Spear PvP (ticks 0-100, charge percent 0-100, 0 = off)");
        } catch (IOException e) {
            UmbraSpearClient.LOGGER.warn("Could not save config", e);
        }
    }
}
