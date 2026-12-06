package industries.angelic.anextratouch.mixins.early.minecraft;

import net.minecraft.block.material.Material;
import net.minecraft.item.ItemDoor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemDoor.class)
public interface AccessorExtraItemDoor {

    @Accessor("doorMaterial")
    Material anextratouch$material();
}
