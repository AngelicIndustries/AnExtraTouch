package industries.angelic.anextratouch.compat;

import java.lang.reflect.Method;

import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;

import cpw.mods.fml.common.Loader;
import industries.angelic.anextratouch.AnExtraTouch;

/** Asks Sound Physics how muffled a sound is where it plays, so what goes with the sound can match it. */
public final class SoundPhysicsCompat {

    private static boolean initialized;
    private static Method getDirectCutoff;

    private SoundPhysicsCompat() {}

    /** The share of a sound's highs that reach the player: 1 without Sound Physics or for sounds it leaves alone. */
    public static float getDirectCutoff(ISound sound, SoundCategory category) {
        if (sound.getAttenuationType() == ISound.AttenuationType.NONE) return 1f;
        if (!initialized) {
            initialized = true;
            if (Loader.isModLoaded("soundphysics")) {
                try {
                    getDirectCutoff = Class.forName("com.sonicether.soundphysics.SoundPhysics")
                        .getMethod(
                            "getDirectCutoff",
                            float.class,
                            float.class,
                            float.class,
                            SoundCategory.class,
                            String.class);
                } catch (NoSuchMethodException e) {
                    AnExtraTouch.LOG.info("This Sound Physics is too old for camera shakes to follow its muffling");
                } catch (ReflectiveOperationException | LinkageError e) {
                    AnExtraTouch.LOG.warn("Could not initialize Sound Physics compatibility", e);
                }
            }
        }
        if (getDirectCutoff != null) {
            try {
                return (Float) getDirectCutoff.invoke(
                    null,
                    sound.getXPosF(),
                    sound.getYPosF(),
                    sound.getZPosF(),
                    category,
                    sound.getPositionedSoundLocation()
                        .toString());
            } catch (ReflectiveOperationException | LinkageError e) {
                AnExtraTouch.LOG.warn("Disabling Sound Physics compatibility after an error", e);
                getDirectCutoff = null;
            }
        }
        return 1f;
    }
}
