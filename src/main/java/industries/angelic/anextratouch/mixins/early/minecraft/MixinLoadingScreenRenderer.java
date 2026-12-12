package industries.angelic.anextratouch.mixins.early.minecraft;

import net.minecraft.client.LoadingScreenRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import industries.angelic.anextratouch.AnExtraTouch;
import industries.angelic.anextratouch.Config;

@Mixin(LoadingScreenRenderer.class)
public class MixinLoadingScreenRenderer {

    @ModifyConstant(method = "resetProgresAndWorkingMessage", constant = @Constant(intValue = -1))
    private int resetProgresAndWorkingMessage(int constant) {
        // vic is null if FML stopped before preInit (e.g. a missing dependency), while other mods
        // like Angelica still drive the loading screen.
        if (!Config.loadingProgressBarEnabled || AnExtraTouch.vic == null) return -1;
        return AnExtraTouch.vic.chunkLoadingProgress;
    }

}
