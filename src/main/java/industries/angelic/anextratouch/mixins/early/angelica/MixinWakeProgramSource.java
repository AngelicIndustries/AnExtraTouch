package industries.angelic.anextratouch.mixins.early.angelica;

import java.util.Optional;

import net.coderbot.iris.shaderpack.ProgramSource;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import industries.angelic.anextratouch.AnExtraTouch;
import industries.angelic.anextratouch.Config;
import industries.angelic.anextratouch.handlers.client.effects.water.WakeShaderAdapter;

@Mixin(value = ProgramSource.class, remap = false)
public abstract class MixinWakeProgramSource {

    @Shadow
    @Final
    private String name;
    @Unique
    private Optional<String> anextratouch$wakeSource;

    @Inject(method = "getFragmentSource", at = @At("RETURN"), cancellable = true)
    private synchronized void anextratouch$waterNormals(CallbackInfoReturnable<Optional<String>> cir) {
        if ((!Config.experimentalWaterWakes && !Config.experimentalRainRipples) || !"gbuffers_water".equals(name))
            return;
        if (anextratouch$wakeSource == null) {
            Optional<String> original = cir.getReturnValue();
            if (!original.isPresent()) return;
            String patched = WakeShaderAdapter
                .patch(name, original.get(), Config.experimentalWaterWakes, Config.experimentalRainRipples);
            anextratouch$wakeSource = Optional.of(patched);
            if (patched.equals(original.get())) {
                AnExtraTouch.LOG.warn("Unrecognized water shader, keeping regular water effects");
            } else {
                AnExtraTouch.LOG.info(
                    "Installed experimental water normal adapter (wakes={}, rain={})",
                    Config.experimentalWaterWakes,
                    Config.experimentalRainRipples);
            }
        }
        cir.setReturnValue(anextratouch$wakeSource);
    }
}
