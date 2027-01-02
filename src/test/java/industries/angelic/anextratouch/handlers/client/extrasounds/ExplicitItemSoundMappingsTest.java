package industries.angelic.anextratouch.handlers.client.extrasounds;

import static org.junit.Assert.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class ExplicitItemSoundMappingsTest {

    private static JsonObject events;

    @BeforeClass
    public static void definitions() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
            ExplicitItemSoundMappingsTest.class.getResourceAsStream("/assets/anextratouch/sounds.json"),
            StandardCharsets.UTF_8)) {
            events = new JsonParser().parse(reader)
                .getAsJsonObject();
        }
    }

    /** The registry name is case-sensitive, and a metadata event wins over the per-item event. */
    private static String target(String event, int metadata) {
        String key = event + "." + metadata;
        if (!events.has(key)) key = event;
        assertTrue("Missing explicit event " + key, events.has(key));
        JsonObject definition = events.getAsJsonObject(key);
        assertEquals(
            "player",
            definition.get("category")
                .getAsString());
        return definition.getAsJsonArray("sounds")
            .get(0)
            .getAsJsonObject()
            .get("name")
            .getAsString();
    }

    private static final Map<String, String> EXPLICIT = new LinkedHashMap<>();

    static {
        for (int meta : new int[] { 25, 26, 27, 28, 29, 30, 31, 53, 54, 55, 56, 63, 64, 65, 66, 67, 68, 69 })
            EXPLICIT.put("appliedenergistics2.item.ItemMultiMaterial." + meta, "metal_bits");
        for (String item : new String[] { "item.ToolBiometricCard", "item.ToolMemoryCard", "item.ToolPriorityCard" })
            EXPLICIT.put("appliedenergistics2." + item, "metal_bits");
        for (String item : new String[] { "energy_card", "quantum_bridge_card" })
            EXPLICIT.put("ae2fc." + item, "metal_bits");
        for (String item : new String[] { "magnetCard", "infinityBoosterCard" })
            EXPLICIT.put("ae2wct." + item, "metal_bits");
        for (int meta : new int[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 })
            EXPLICIT.put("ImmersiveEngineering.toolupgrade." + meta, "metal_bits");
        EXPLICIT.put("Mekanism.Polyethene", "piece");
        EXPLICIT.put("Mekanism.ConfigurationCard", "metal_bits");
        EXPLICIT.put("MetallurgyCore.metallurgyCore.oreFinder", "gear.iron");
        EXPLICIT.put("DefenseTech.missile", "metal");
        for (String item : new String[] { "itemBatRE", "itemBatREDischarged", "itemAdvBat", "itemBatSU",
            "itemBatChargeRE", "itemBatChargeAdv", "itemBatChargeCrystal", "itemBatChargeLamaCrystal" })
            EXPLICIT.put("IC2." + item, "metal_bits");
        EXPLICIT.put("IC2.itemupgradekit", "metal_bits");
        EXPLICIT.put("ringsofdistance.ringofdistance", "ring");
        for (String item : new String[] { "itemExistingItemFilter", "itemPowerItemFilter", "itemLimitedItemFilter",
            "itemModItemFilter" }) EXPLICIT.put("EnderIO." + item, "metal_bits");
        EXPLICIT.put("RandomThings.filter", "paper");
        EXPLICIT.put("RandomThings.dropFilter", "gear.leather");
        EXPLICIT.put("ganyssurface.villageFinder", "gear.leather");
        EXPLICIT.put("enderioaddons.itemMachineParts.6", "metal_bits");
    }

    @Test
    public void explicitItemsUseTheirFamily() {
        for (Map.Entry<String, String> entry : EXPLICIT.entrySet()) {
            assertEquals(
                "Wrong family for " + entry.getKey(),
                "anextratouch:item.category." + entry.getValue(),
                target("item.pickup." + entry.getKey(), 0));
        }
    }

    @Test
    public void sharedEventsResolveSubtypesByMetadata() {
        // Only the AE2 card metadata is mapped; the other ItemMultiMaterial parts keep their guesses.
        assertEquals(
            "anextratouch:item.category.metal_bits",
            target("item.pickup.appliedenergistics2.item.ItemMultiMaterial", 55));
        assertFalse(events.has("item.pickup.appliedenergistics2.item.ItemMultiMaterial"));
        // The Missile Module is a whole missile too.
        assertEquals("anextratouch:item.category.metal", target("item.pickup.DefenseTech.missile", 23));
        assertEquals("anextratouch:item.category.metal", target("item.pickup.DefenseTech.missile", 0));
        assertEquals("anextratouch:item.category.metal", target("item.pickup.DefenseTech.missile", 27));
        assertEquals("anextratouch:item.category.piece", target("item.pickup.Mekanism.Polyethene", 3));
        assertEquals("anextratouch:item.category.ring", target("item.pickup.ringsofdistance.ringofdistance", 2));
        assertEquals("anextratouch:item.category.metal_bits", target("item.pickup.IC2.itemBatChargeCrystal", 1));
        assertEquals("anextratouch:item.category.metal_bits", target("item.pickup.IC2.itemBatChargeCrystal", 26));
    }
}
