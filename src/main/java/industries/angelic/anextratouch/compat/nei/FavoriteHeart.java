package industries.angelic.anextratouch.compat.nei;

import java.lang.reflect.Field;

import org.lwjgl.opengl.GL11;

import codechicken.nei.drawable.DrawableResource;
import codechicken.nei.recipe.GuiFavoriteButton;
import industries.angelic.anextratouch.AnExtraTouch;

/** NEI's filled favorite heart. NEI 2.9.19 replaced GuiFavoriteButton.ICON_STATE_ON with a themed icon. */
public abstract class FavoriteHeart {

    private static FavoriteHeart heart;

    public static FavoriteHeart get() {
        if (heart == null) heart = themed() ? new ThemedFavoriteHeart() : new Legacy();
        return heart;
    }

    private static boolean themed() {
        try {
            Class.forName("codechicken.nei.theme.UIRecipeTexture", false, FavoriteHeart.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    public abstract int getWidth();

    public abstract int getHeight();

    /** Draws the heart at 0, 0 with the given opacity. */
    public abstract void draw(float alpha);

    private static final class Legacy extends FavoriteHeart {

        private final DrawableResource icon;

        private Legacy() {
            DrawableResource found = null;
            try {
                Field field = GuiFavoriteButton.class.getDeclaredField("ICON_STATE_ON");
                field.setAccessible(true);
                found = (DrawableResource) field.get(null);
            } catch (ReflectiveOperationException | ClassCastException e) {
                AnExtraTouch.LOG.warn("Could not find NEI's favorite heart", e);
            }
            icon = found;
        }

        @Override
        public int getWidth() {
            return icon == null ? 0 : icon.width;
        }

        @Override
        public int getHeight() {
            return icon == null ? 0 : icon.height;
        }

        @Override
        public void draw(float alpha) {
            if (icon == null) return;
            GL11.glColor4f(1, 1, 1, alpha);
            icon.draw(0, 0);
        }
    }
}
