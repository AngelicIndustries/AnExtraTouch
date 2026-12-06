package industries.angelic.anextratouch.handlers.client.extrasounds;

import static org.junit.Assert.*;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.BeforeClass;
import org.junit.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class DimensionalDoorsInventorySoundsTest {

    private static JsonObject events;

    @BeforeClass
    public static void definitions() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
            DimensionalDoorsInventorySoundsTest.class.getResourceAsStream("/assets/anextratouch/sounds.json"),
            StandardCharsets.UTF_8)) {
            events = new JsonParser().parse(reader)
                .getAsJsonObject();
        }
    }

    private void aliases(String target, String... registryNames) {
        for (String name : registryNames) {
            String key = "item.pickup.dimdoors." + name;
            assertTrue("Missing case-sensitive registration: " + key, events.has(key));
            JsonObject definition = events.getAsJsonObject(key);
            assertEquals(
                "player",
                definition.get("category")
                    .getAsString());
            JsonObject sound = definition.getAsJsonArray("sounds")
                .get(0)
                .getAsJsonObject();
            assertEquals(
                name,
                "anextratouch:item." + target,
                sound.get("name")
                    .getAsString());
            assertEquals(
                "event",
                sound.get("type")
                    .getAsString());
        }
    }

    @Test
    public void riftToolsAndLimboMaterialsFollowWhatTheyAreMadeOf() {
        aliases("category.keys", "Rift Key");
        aliases("category.gear.iron", "Rift Signature", "Stabilized Rift Signature");
        aliases("category.gear.golden", "Rift Remover");
        aliases("category.gear.diamond", "Rift Stabilizer");
        aliases("pickup.minecraft.string", "World Thread", "Frayed Filament", "Infrangible Fiber", "Enduring Fibers");
        aliases("category.banner", "Stable Fabric Item", "Liminal Lint", "Fabric of Finality");
        // Solid Static is a sand block to the classifier; it gets a burst of static.
        assertEquals(
            "anextratouch:item/static/burst",
            events.getAsJsonObject("item.pickup.dimdoors.Solid Static")
                .getAsJsonArray("sounds")
                .get(0)
                .getAsJsonObject()
                .get("name")
                .getAsString());
        // The Rift Blade is an emerald sword and the discs are records: the classifier has them.
        assertFalse(events.has("item.pickup.dimdoors.Rift Blade"));
        assertFalse(events.has("item.pickup.dimdoors.Music Disc Creepy"));
    }

    @Test
    public void doorsSoundLikeTheDoorsTheyAreMadeFrom() {
        // Door items sound like their material; the Golden Door's item claims wood.
        aliases("category.iron", "Golden Door Item");
        assertFalse(events.has("item.pickup.dimdoors.Dimensional Door Item"));
        assertFalse(events.has("item.pickup.dimdoors.Warp Door Item"));
        assertFalse(events.has("item.pickup.dimdoors.Quartz Door Item"));
        // Variants made from copper and bamboo doors, which plain material can't tell apart.
        aliases(
            "category.copper",
            "dungeon_door.etfuturum.copper_door.item",
            "dungeon_door.etfuturum.waxed_weathered_copper_door.item");
        aliases(
            "pickup.minecraft.bamboo",
            "warp_door.Growthcraft_Bamboo.grc.bambooDoor.item",
            "warp_door.etfuturum.bamboo_door.item",
            "warp_door.etfuturum.bop_bamboo_door.item",
            "warp_door.plantmegapack.bambooMosoDoor.item");
        assertFalse(events.has("item.pickup.dimdoors.warp_door.etfuturum.door_birch.item"));
        // Trapdoor variants are block items with their base's sound, and follow a base AET defines.
        aliases(
            "pickup.TwilightForest.tile.TFTrapDoorCanopy",
            "transdimensional_trapdoor.TwilightForest.tile.TFTrapDoorCanopy");
        assertFalse(events.has("item.pickup.dimdoors.transdimensional_trapdoor.etfuturum.trapdoor_birch"));
    }
}
