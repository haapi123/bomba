package com.betterloka.duel;

import com.betterloka.BetterLoka;
import com.betterloka.config.BetterLokaConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * Duels Bind: a sound of the player's choosing when Loka says a duel has been found. Heard by the
 * player only; it joins nothing and sends nothing.
 *
 * <p>Another sound is an {@code .ogg} in {@code assets/betterloka/sounds/duel}, a line in
 * {@code sounds.json}, and a line in {@link Sound}.
 */
public final class DuelBind {
    /** The sounds to choose from, in the order they are offered. */
    public enum Sound {
        DEFAULT("default", "Default"),
        FACEIT("faceit", "Faceit Song");

        private final String id;
        private final String label;

        Sound(String id, String label) {
            this.id = id;
            this.label = label;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        /** The one a config names, or the first if it names none there is. */
        public static Sound of(String id) {
            for (Sound sound : values()) {
                if (sound.id.equals(id)) {
                    return sound;
                }
            }
            return DEFAULT;
        }

        /** The one {@code step} places along, going round. */
        public Sound step(int step) {
            return values()[Math.floorMod(ordinal() + step, values().length)];
        }
    }

    private static SoundInstance playing;

    private DuelBind() {
    }

    /** A duel has been found. */
    static void found(BetterLokaConfig config) {
        if (config.duelBindEnabled()) {
            play(config);
        }
    }

    /** Plays the chosen sound, in place of one still playing. */
    public static void play(BetterLokaConfig config) {
        stop();
        Sound sound = Sound.of(config.duelBindSound());
        playing = new SimpleSoundInstance(Identifier.fromNamespaceAndPath(BetterLoka.MOD_ID, "duel." + sound.id()),
                SoundSource.MASTER, config.duelBindVolume() / 100f, 1f, RandomSource.create(), false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        Minecraft.getInstance().getSoundManager().play(playing);
    }

    public static boolean isPlaying() {
        return playing != null && Minecraft.getInstance().getSoundManager().isActive(playing);
    }

    public static void stop() {
        if (playing != null) {
            Minecraft.getInstance().getSoundManager().stop(playing);
            playing = null;
        }
    }
}
