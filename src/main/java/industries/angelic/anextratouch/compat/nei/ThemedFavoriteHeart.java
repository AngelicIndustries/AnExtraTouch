package industries.angelic.anextratouch.compat.nei;

import org.lwjgl.opengl.GL11;

import codechicken.nei.theme.ButtonSkin;
import codechicken.nei.theme.UIRecipeTexture;
import codechicken.nei.theme.UIWidgetTexture;
import industries.angelic.anextratouch.AnExtraTouch;

/** NEI 2.9.19 and later: the favorite icon in the color of an active favorite button. */
final class ThemedFavoriteHeart extends FavoriteHeart {

    private final ButtonSkin skin = skin();

    // NEI 2.9.22 moved the active favorite button from UIWidgetTexture.BUTTON_FAVORITE to UIRecipeTexture
    private static ButtonSkin skin() {
        try {
            return (ButtonSkin) UIRecipeTexture.class.getField("BUTTON_FAVORITE_ACTIVE")
                .get(null);
        } catch (ReflectiveOperationException ignored) {}
        try {
            return (ButtonSkin) UIWidgetTexture.class.getField("BUTTON_FAVORITE")
                .get(null);
        } catch (ReflectiveOperationException e) {
            AnExtraTouch.LOG.warn("Could not find NEI's favorite button color", e);
            return null;
        }
    }

    @Override
    public int getWidth() {
        return UIRecipeTexture.ICON_FAVORITE.getWidth();
    }

    @Override
    public int getHeight() {
        return UIRecipeTexture.ICON_FAVORITE.getHeight();
    }

    @Override
    public void draw(float alpha) {
        int argb = skin == null ? 0xFFFFFFFF : skin.foreground(true, false, false);
        GL11.glColor4f(
            (argb >> 16 & 255) / 255F,
            (argb >> 8 & 255) / 255F,
            (argb & 255) / 255F,
            (argb >>> 24) / 255F * alpha);
        UIRecipeTexture.ICON_FAVORITE.draw(0, 0);
    }
}
