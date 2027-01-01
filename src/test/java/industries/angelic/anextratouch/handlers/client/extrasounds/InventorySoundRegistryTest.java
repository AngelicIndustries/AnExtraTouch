package industries.angelic.anextratouch.handlers.client.extrasounds;

import static org.junit.Assert.*;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

import net.minecraft.item.Item;
import net.minecraft.item.ItemBoat;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemBucket;
import net.minecraft.item.ItemDye;
import net.minecraft.item.ItemEmptyMap;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemLead;
import net.minecraft.item.ItemMinecart;
import net.minecraft.item.ItemSaddle;
import net.minecraft.item.ItemSoup;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import industries.angelic.anextratouch.handlers.client.ItemSoundRegistry;

public class InventorySoundRegistryTest {

    private static int nextId = 31800;

    @Before
    @After
    public void resetOverrides() {
        ItemSoundRegistry.reload(new String[0]);
    }

    private ItemStack stack(Item item) throws Exception {
        Method add = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        add.setAccessible(true);
        int id = nextId++;
        add.invoke(Item.itemRegistry, id, "aet_inventory_test:item" + id, item);
        return new ItemStack(item);
    }

    @Test
    public void generatedItemFamiliesUseDefinedCategoriesInsteadOfGenericClicks() throws Exception {
        Item[] items = { new ItemBoat(), new ItemMinecart(0), new ItemSaddle(), new ItemLead(), new ItemEmptyMap() {},
            new ItemDye(), new ItemSoup(6), new ItemBucket(null), new ItemBow(), new ItemFishingRod() };
        JsonObject definitions;
        try (InputStreamReader reader = new InputStreamReader(
            getClass().getResourceAsStream("/assets/anextratouch/sounds.json"),
            StandardCharsets.UTF_8)) {
            definitions = new JsonParser().parse(reader)
                .getAsJsonObject();
        }
        for (Item item : items) {
            ResourceLocation sound = InventorySoundRegistry.fallback(stack(item));
            assertNotEquals(
                item.getClass()
                    .getName(),
                ExtraSounds.id("item.pickup"),
                sound);
            assertTrue(
                "Missing sound for " + item.getClass()
                    .getName() + ": " + sound,
                definitions.has(sound.getResourcePath()));
        }
    }

    @Test
    public void hoesUseTheirOwnMaterialRatherThanAlwaysIron() throws Exception {
        assertEquals(
            ExtraSounds.id("item.category.gear.wood"),
            InventorySoundRegistry.fallback(stack(new ItemHoe(Item.ToolMaterial.WOOD))));
        assertEquals(
            ExtraSounds.id("item.category.gear.diamond"),
            InventorySoundRegistry.fallback(stack(new ItemHoe(Item.ToolMaterial.EMERALD))));
    }

    @Test
    public void explicitClassifierOverridesStillWinForNewFamilies() throws Exception {
        ItemStack boat = stack(new ItemBoat());
        String name = Item.itemRegistry.getNameForObject(boat.getItem());
        ItemSoundRegistry.reload(new String[] { name + "=none" });
        assertEquals(ExtraSounds.id("muted"), InventorySoundRegistry.fallback(boat));
        ItemSoundRegistry.reload(new String[] { name + "=book" });
        assertEquals(ExtraSounds.id("item.category.paper"), InventorySoundRegistry.fallback(boat));
    }

    private ItemStack named(String unlocalized) throws Exception {
        return stack(new Item() {

            @Override
            public String getUnlocalizedName(ItemStack stack) {
                return unlocalized;
            }
        });
    }

    @Test
    public void unclassifiedModdedMaterialFormsUseTheirFamilies() throws Exception {
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.ingotCopper")));
        assertEquals(
            ExtraSounds.id("item.category.metal_bits"),
            InventorySoundRegistry.fallback(named("item.test.nuggetIron")));
        assertEquals(
            ExtraSounds.id("item.category.metal_sheets"),
            InventorySoundRegistry.fallback(named("item.test.plateSteel")));
        assertEquals(
            ExtraSounds.id("item.category.loose_metal"),
            InventorySoundRegistry.fallback(named("item.test.clumpIron")));
        assertEquals(
            ExtraSounds.id("item.category.dust"),
            InventorySoundRegistry.fallback(named("item.test.dustUranium")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.gearIron")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.rodCopper")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.crystalCertus")));
        assertEquals(
            ExtraSounds.id("item.category.metal_bits"),
            InventorySoundRegistry.fallback(named("item.test.circuitBasic")));
        assertEquals(
            ExtraSounds.id("item.category.wood"),
            InventorySoundRegistry.fallback(named("item.test.plateWooden")));
        assertEquals(
            ExtraSounds.id("item.category.stone"),
            InventorySoundRegistry.fallback(named("item.test.gearStone")));
        assertEquals(
            ExtraSounds.id("item.category.piece"),
            InventorySoundRegistry.fallback(named("item.test.rodHDPE")));
    }

    @Test
    public void unclassifiedModdedItemsUseSpecialFamiliesAndKeepUnknownsGeneric() throws Exception {
        assertEquals(
            ExtraSounds.id("item.category.food_dry"),
            InventorySoundRegistry.fallback(named("item.test.bread")));
        assertEquals(
            ExtraSounds.id("item.category.metal_sheets"),
            InventorySoundRegistry.fallback(named("item.test.foodPlate")));
        assertEquals(
            ExtraSounds.id("item.category.crunchy_dry"),
            InventorySoundRegistry.fallback(named("item.test.cookie")));
        assertEquals(ExtraSounds.id("item.category.bowl"), InventorySoundRegistry.fallback(named("item.test.soup")));
        assertEquals(ExtraSounds.id("item.category.meat"), InventorySoundRegistry.fallback(named("item.test.beef")));
        assertEquals(ExtraSounds.id("item.category.fruit"), InventorySoundRegistry.fallback(named("item.test.berry")));
        assertEquals(ExtraSounds.id("item.category.egg"), InventorySoundRegistry.fallback(named("item.test.egg")));
        assertEquals(
            ExtraSounds.id("item.category.paper"),
            InventorySoundRegistry.fallback(named("item.test.blueprint")));
        assertEquals(ExtraSounds.id("item.category.ring"), InventorySoundRegistry.fallback(named("item.test.ring")));
        assertEquals(
            ExtraSounds.id("item.category.amulet"),
            InventorySoundRegistry.fallback(named("item.test.amulet")));
        assertEquals(
            ExtraSounds.id("item.category.paper"),
            InventorySoundRegistry.fallback(named("item.test.templateOnly")));
        assertEquals(
            ExtraSounds.id("item.category.keys"),
            InventorySoundRegistry.fallback(named("item.test.storageKey")));
        assertEquals(
            ExtraSounds.id("item.category.arrow"),
            InventorySoundRegistry.fallback(named("item.test.enderArrow")));
        assertEquals(
            ExtraSounds.id("item.category.paper"),
            InventorySoundRegistry.fallback(named("item.test.mantleManual")));
        assertEquals(
            ExtraSounds.id("item.pickup"),
            InventorySoundRegistry.fallback(named("item.test.wirelessReceiver")));
        assertEquals(ExtraSounds.id("item.pickup"), InventorySoundRegistry.fallback(named("item.test.mysteryBox")));
        assertEquals(ExtraSounds.id("item.pickup"), InventorySoundRegistry.fallback(named("item.test.pocketSquid")));
    }

    @Test
    public void moddedMechanicalPartsAndToolsUseMetalFamilies() throws Exception {
        assertEquals(
            ExtraSounds.id("item.category.metal_bits"),
            InventorySoundRegistry.fallback(named("item.test.BasicCapacitor")));
        assertEquals(
            ExtraSounds.id("item.category.metal_bits"),
            InventorySoundRegistry.fallback(named("item.test.BasicControlCircuit")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.itemGasConduit")));
        assertEquals(
            ExtraSounds.id("item.category.metal_sheets"),
            InventorySoundRegistry.fallback(named("item.test.itemPlateObsidian")));
        assertEquals(
            ExtraSounds.id("item.category.gear.iron"),
            InventorySoundRegistry.fallback(named("item.test.itemToolWrench")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.EnrichedIron")));
        assertEquals(
            ExtraSounds.id("item.category.loose_metal"),
            InventorySoundRegistry.fallback(named("item.test.RawOsmiumOre")));
        assertEquals(
            ExtraSounds.id("item.category.piece"),
            InventorySoundRegistry.fallback(named("item.test.itemRubber")));
        assertEquals(
            ExtraSounds.id("item.category.dust"),
            InventorySoundRegistry.fallback(named("item.test.itemAshes")));
        assertEquals(ExtraSounds.id("item.pickup"), InventorySoundRegistry.fallback(named("item.test.conduitBinder")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.stickIron")));
        assertEquals(
            ExtraSounds.id("item.category.stone"),
            InventorySoundRegistry.fallback(named("item.test.obsidianStick")));
        assertEquals(
            ExtraSounds.id("item.category.dust"),
            InventorySoundRegistry.fallback(named("item.test.yellow_cake_uranium")));
        assertEquals(
            ExtraSounds.id("item.category.metal_sheets"),
            InventorySoundRegistry.fallback(named("item.test.foodGrill")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.itemUran235")));
        assertEquals(
            ExtraSounds.id("item.category.metal"),
            InventorySoundRegistry.fallback(named("item.test.itemMOX")));
        assertEquals(
            ExtraSounds.id("item.category.gear.iron"),
            InventorySoundRegistry.fallback(named("item.test.javelin")));
    }

    @Test
    public void categoryOverridesSetInventoryFamiliesForWholeItemsAndMetadata() throws Exception {
        Item item = new Item().setHasSubtypes(true);
        ItemStack whole = stack(item);
        String name = Item.itemRegistry.getNameForObject(item);
        ItemSoundRegistry.reload(new String[] { name + "=metal" });
        assertEquals(ExtraSounds.id("item.category.metal"), InventorySoundRegistry.fallback(whole));
        ItemSoundRegistry.reload(new String[] { name + "@3=metal_sheets", name + "=dust" });
        assertEquals(ExtraSounds.id("item.category.dust"), InventorySoundRegistry.fallback(new ItemStack(item, 1, 2)));
        assertEquals(
            ExtraSounds.id("item.category.metal_sheets"),
            InventorySoundRegistry.fallback(new ItemStack(item, 1, 3)));
        ItemSoundRegistry.reload(new String[] { name + "=none" });
        assertEquals(ExtraSounds.id("muted"), InventorySoundRegistry.fallback(whole));
        ItemSoundRegistry.reload(new String[] { name + "=not_a_category" });
        assertEquals(ExtraSounds.id("item.pickup"), InventorySoundRegistry.fallback(whole));
    }
}
