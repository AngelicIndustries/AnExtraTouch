package industries.angelic.anextratouch.handlers.client.extrasounds;

import static org.junit.Assert.*;

import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import net.minecraft.block.material.Material;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemBoat;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemBucket;
import net.minecraft.item.ItemDye;
import net.minecraft.item.ItemEmptyMap;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemLead;
import net.minecraft.item.ItemMinecart;
import net.minecraft.item.ItemMonsterPlacer;
import net.minecraft.item.ItemSaddle;
import net.minecraft.item.ItemSoup;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import industries.angelic.anextratouch.AnExtraTouch;
import industries.angelic.anextratouch.handlers.client.ItemSoundRegistry;
import industries.angelic.anextratouch.varinstances.VarInstanceClient;

public class InventorySoundRegistryTest {

    private static int nextId = 31800;

    @Before
    @After
    public void resetOverrides() {
        ItemSoundRegistry.reload(new String[0]);
        ModdedItemSounds.oreNames = stack -> Collections.emptyList();
        AnExtraTouch.vic = null;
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
    public void doorItemsSoundLikeTheMaterialTheyAreMadeOf() throws Exception {
        JsonObject definitions;
        try (InputStreamReader reader = new InputStreamReader(
            getClass().getResourceAsStream("/assets/anextratouch/sounds.json"),
            StandardCharsets.UTF_8)) {
            definitions = new JsonParser().parse(reader)
                .getAsJsonObject();
        }
        Material[] materials = { Material.wood, Material.iron, Material.rock };
        String[] categories = { "wood", "iron", "stone" };
        for (int i = 0; i < materials.length; i++) {
            ResourceLocation sound = InventorySoundRegistry.door(materials[i]);
            assertEquals(ExtraSounds.id("item.category." + categories[i]), sound);
            assertTrue(definitions.has(sound.getResourcePath()));
        }
        assertEquals(ExtraSounds.id("item.pickup"), InventorySoundRegistry.door(Material.glass));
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

    private ItemStack named(String registryName, Item item) throws Exception {
        Method add = Item.itemRegistry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        add.setAccessible(true);
        add.invoke(Item.itemRegistry, nextId++, registryName, item);
        return new ItemStack(item);
    }

    private void assertFamily(String family, String unlocalized) throws Exception {
        assertFamily(family, stack(new Item().setUnlocalizedName(unlocalized)));
    }

    private void assertFamily(String family, ItemStack stack) {
        assertEquals(
            stack.getUnlocalizedName(),
            ExtraSounds.id(family == null ? "item.pickup" : "item.category." + family),
            InventorySoundRegistry.fallback(stack));
    }

    @Test
    public void everyFamilyHasADefinition() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
            getClass().getResourceAsStream("/assets/anextratouch/sounds.json"),
            StandardCharsets.UTF_8)) {
            JsonObject definitions = new JsonParser().parse(reader)
                .getAsJsonObject();
            for (ItemSoundRegistry.Category category : ItemSoundRegistry.Category.values()) {
                if (category.inventoryFamily != null)
                    assertTrue(category.name(), definitions.has("item.category." + category.inventoryFamily));
            }
        }
    }

    @Test
    public void moddedItemsSoundLikeWhatTheirIdsSay() throws Exception {
        assertFamily("metal", "test.ingotCopper");
        assertFamily("metal", "copper_ingot");
        assertFamily("metal", "test.EnrichedIron");
        assertFamily("metal", "itemUran235");
        assertFamily("metal", "itemGasConduit");
        assertFamily("metal_bits", "nuggetIron");
        assertFamily("metal_bits", "BasicControlCircuit");
        assertFamily("metal_bits", "batteries");
        assertFamily("metal_sheets", "itemPlates");
        assertFamily("loose_metal", "clumpIron");
        assertFamily("dust", "dustUranium");
        assertFamily("dust", "itemAshes");
        assertFamily("gear.iron", "itemToolWrench");
        assertFamily("paper", "mantleManual");
        assertFamily("ring", "ring");
        assertFamily("amulet", "amulet");
        assertFamily("arrow", "enderArrow");
        assertFamily("keys", "ironKey");
    }

    @Test
    public void materialsDecideTheSoundOfPartsAndTools() throws Exception {
        assertFamily("wood", "gearWood");
        assertFamily("wood", "woodenHammer");
        assertFamily("stone", "gearStone");
        assertFamily("piece", "rodHDPE");
        assertFamily("wood", "stick");
        assertFamily("metal", "stickIron");
        assertFamily("stone", "obsidianStick");
        assertFamily("metal_bits", "siliconChip");
    }

    @Test
    public void gemsAreMaterials() throws Exception {
        assertFamily("dust", "dustDiamond");
        assertFamily("dust", "dustCertusQuartz");
        assertFamily("gear.iron", "dagger.diamond");
        assertFamily("metal", "gemDiamond");
        assertFamily("metal", "itemPartIndustrialDiamond");
        assertFamily("metal", "quartz");
        ModdedItemSounds.oreNames = stack -> Collections.singletonList("dustNetherQuartz");
        assertFamily("dust", "metal");
    }

    @Test
    public void partsKeepTheirSoundWhateverTheyAreFor() throws Exception {
        for (String name : new String[] { "ItemMaterial.CardOreFilter", "magnetCard", "upgrade.diamond", "upgrade.ruby",
            "toolupgrade.drill_waterproof", "toolupgrade.revolver_bayonet", "itemupgradekit", "batteryCrystal",
            "itemExistingItemFilter" }) {
            assertFamily("metal_bits", name);
        }
        assertFamily(null, "cardinal");
        assertFamily("metal", "clusterMissile");
        assertFamily("gear.iron", "oreFinder");
        assertFamily("piece", named("Mekanism:Polyethene", new Item().setUnlocalizedName("PlaStick")));
    }

    @Test
    public void armorSoundsLikeItsEquipCategory() throws Exception {
        String[][] cases = { { "light", "FUR", "leather" }, { "medium", "CHAIN_LEATHER", "chain" },
            { "heavy", "NETHER", "iron" }, { "heavy", "GOLD", "golden" }, { "heavy", "wood", "wood" },
            { "heavy", "CLOTH", "iron" }, { "crystal", "DIAMOND", "diamond" }, { "netherite", "X", "netherite" },
            { "turtle", "IRON", "turtle" }, { "generic", "IRON", "generic" }, { "none", "IRON", "iron" },
            { "elytra", "X", "generic" } };
        for (String[] c : cases) {
            assertEquals(
                c[0] + " " + c[1],
                ExtraSounds.id("item.category.gear." + c[2]),
                InventorySoundRegistry.armor(c[0], c[1]));
        }
    }

    @Test
    public void customToolMaterialsSoundLikeTheirVanillaKind() throws Exception {
        String[][] cases = { { "NETHER", "iron" }, { "BRONZE", "iron" }, { "IRONWOOD", "iron" },
            { "CERTUS_QUARTZ", "diamond" }, { "AMETHYST", "diamond" }, { "FLINT", "stone" }, { "HARD_WOOD", "wood" },
            { "WOOD", "wood" }, { "GOLD", "golden" }, { "EMERALD", "diamond" } };
        for (String[] c : cases) {
            assertEquals(c[0], ExtraSounds.id("item.category.gear." + c[1]), InventorySoundRegistry.tool(c[0]));
        }
        assertFamily("gear.generic", stack(new ItemBow()));
    }

    @Test
    public void itemOverridesApplyToArmor() throws Exception {
        AnExtraTouch.vic = new VarInstanceClient();
        ItemStack stack = stack(new ItemArmor(ItemArmor.ArmorMaterial.IRON, 0, 0));
        String name = Item.itemRegistry.getNameForObject(stack.getItem());
        assertFamily("gear.iron", stack);
        ItemSoundRegistry.reload(new String[] { name + "=leather" });
        assertFamily("gear.leather", stack);
        ItemSoundRegistry.reload(new String[] { name + "=none" });
        assertEquals(ExtraSounds.id("muted"), InventorySoundRegistry.fallback(stack));
    }

    @Test
    public void bagsSoundLikeLeather() throws Exception {
        assertFamily("gear.leather", "backpack");
        assertFamily("gear.leather", "enderPouch");
    }

    @Test
    public void wordsInsideOtherWordsDoNotCount() throws Exception {
        for (String name : new String[] { "squash", "rabbitcooked", "marigold", "gelatin", "stool", "horseshoe",
            "eggshell", "spring", "monkey", "widget", "mysteryBox", "wirelessReceiver", "pocketSquid", "fishingNet",
            "appleCore" }) {
            assertFamily(null, name);
        }
    }

    @Test
    public void modIdsDoNotCount() throws Exception {
        assertFamily(null, named("IronChest:widget", new Item().setUnlocalizedName("IronChest:widget")));
        assertFamily(null, named("GalacticraftCore:item.parachute", new Item().setUnlocalizedName("parachute")));
        assertFamily("gear.iron", named("BuildCraft|Core:wrenchItem", new Item().setUnlocalizedName("wrenchItem")));
    }

    @Test
    public void renamingAnItemKeepsItsSound() throws Exception {
        ItemStack stack = stack(new Item().setUnlocalizedName("widget"));
        stack.setStackDisplayName("My Ring");
        assertFamily(null, stack);
    }

    @Test
    public void oreDictionaryNamesComeBeforeIds() throws Exception {
        Item item = new Item().setHasSubtypes(true)
            .setUnlocalizedName("ring");
        stack(item);
        ModdedItemSounds.oreNames = stack -> stack.getItemDamage() == 2 ? Arrays.asList("unknownThing", "plateAetTest")
            : Collections.emptyList();
        assertFamily("metal_sheets", new ItemStack(item, 1, 2));
        assertFamily("ring", new ItemStack(item, 1, 3));
    }

    @Test
    public void foodWordsOnlyCountOnFood() throws Exception {
        assertFamily("fruit", stack(new ItemFood(1, false).setUnlocalizedName("blueberries")));
        assertFamily("crunchy_dry", stack(new ItemFood(1, false).setUnlocalizedName("potatoChips")));
        assertFamily("bowl", stack(new ItemFood(1, false).setUnlocalizedName("tomatoSoup")));
        assertFamily("bowl", stack(new ItemFood(1, false).setUnlocalizedName("bowl.glowshroom")));
        assertFamily("meat", stack(new ItemFood(1, false).setUnlocalizedName("cookedFish")));
        assertFamily("meat", stack(new ItemFood(1, true).setUnlocalizedName("mysteryRoast")));
        assertFamily("food_dry", stack(new ItemFood(1, false).setUnlocalizedName("toast")));
        assertFamily("potion", stack(new ItemFood(1, false) {

            @Override
            public EnumAction getItemUseAction(ItemStack stack) {
                return EnumAction.drink;
            }
        }.setUnlocalizedName("appleJuice")));
    }

    @Test
    public void spawnEggsSoundLikeVanillaOnes() throws Exception {
        assertFamily("wet_slippery", stack(new ItemMonsterPlacer()));
        assertFamily("wet_slippery", "spawn_egg_tiger");
        assertFamily("wet_slippery", "natura.spawnegg");
        assertFamily("egg", "duck_egg");
    }

    @Test
    public void overridesSetFamiliesAndUtilityTurnsTheGuessOff() throws Exception {
        Item item = new Item().setHasSubtypes(true)
            .setUnlocalizedName("ingotCopper");
        ItemStack stack = stack(item);
        String name = Item.itemRegistry.getNameForObject(item);
        ItemSoundRegistry.reload(new String[] { name + "@3=metal_sheets", name + "=dust" });
        assertFamily("dust", new ItemStack(item, 1, 2));
        assertFamily("metal_sheets", new ItemStack(item, 1, 3));
        ItemSoundRegistry.reload(new String[] { name + "=utility" });
        assertFamily(null, stack);
        ItemSoundRegistry.reload(new String[] { name + "=none" });
        assertEquals(ExtraSounds.id("muted"), InventorySoundRegistry.fallback(stack));
        ItemSoundRegistry.reload(new String[] { name + "=not_a_category" });
        assertFamily("metal", stack);
    }
}
