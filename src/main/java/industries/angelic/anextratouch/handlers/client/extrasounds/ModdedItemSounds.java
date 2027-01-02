package industries.angelic.anextratouch.handlers.client.extrasounds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import industries.angelic.anextratouch.handlers.client.ItemSoundRegistry.Category;

/**
 * Guesses an inventory sound family for items without an explicit event or a built-in mapping.
 * Ore dictionary names are checked first, then whole words of the item's own ids. Display names are
 * left out on purpose: they change with the language and with anvil renames.
 * Keep the words generic. Items that need more than that get their own event in sounds.json.
 */
final class ModdedItemSounds {

    private static final String GEMS = "diamond emerald ruby sapphire amethyst topaz peridot quartz";
    private static final Pattern WORD_BREAK = Pattern
        .compile("[^A-Za-z]+|(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");
    private static final Pattern SEGMENT_BREAK = Pattern.compile("[.:/|]");

    /** Items that often name their variant after themselves, such as a diamond upgrade. */
    private static final Map<String, Category> PARTS = new HashMap<>();
    /** What an item is. The last such word of a name wins, so an iron key is a key. */
    private static final Map<String, Category> FORMS = new HashMap<>();
    /** What an item is made of. Used for forms that take their sound from the material, or without a form. */
    private static final Map<String, Category> MATERIALS = new HashMap<>();
    /** Words that only mean food on an actual food item. */
    private static final Map<String, Category> FOODS = new HashMap<>();

    static {
        put(PARTS, Category.METAL_BITS, "upgrade battery");

        put(
            FORMS,
            Category.METAL,
            "ingot gear cog rod alloy gem crystal shaft bearing rotor turbine conduit pipe motor engine magnet");
        put(
            FORMS,
            Category.METAL_BITS,
            "nugget screw rivet coin wire cable circuit processor chip transistor capacitor coil servo"
                + " module bullet");
        put(FORMS, Category.METAL_SHEETS, "plate sheet foil casing panel hull chassis");
        put(FORMS, Category.LOOSE_METAL, "ore clump crushed cluster");
        put(FORMS, Category.DUST, "dust powder ash flour salt sulfur sulphur saltpeter niter dye seed string feather");
        put(FORMS, Category.WOOD, "stick plank handle");
        put(FORMS, Category.LEATHER, "backpack pouch");
        put(FORMS, Category.RING, "ring");
        put(FORMS, Category.AMULET, "amulet pendant necklace");
        put(
            FORMS,
            Category.PAPER,
            "paper blueprint schematic scroll parchment note letter journal book manual tome codex");
        put(FORMS, Category.KEYS, "key");
        put(FORMS, Category.ARROW, "arrow dart");
        put(FORMS, Category.EGG, "egg");
        put(FORMS, Category.WET_SLIPPERY, "spawnegg");
        put(
            FORMS,
            Category.TOOL,
            "hammer mallet wrench drill saw chainsaw crowbar screwdriver blade knife dagger spear javelin shovel"
                + " pickaxe sickle scythe gun pistol revolver rifle musket shotgun toolbox");

        put(MATERIALS, Category.WOOD, "wood wooden bamboo");
        put(MATERIALS, Category.STONE, "stone cobblestone flint obsidian basalt marble granite diorite andesite");
        put(MATERIALS, Category.PIECE, "plastic rubber silicon silicone ceramic polyethylene hdpe");
        put(MATERIALS, Category.LEATHER, "leather cloth fabric silk hemp");
        put(
            MATERIALS,
            Category.METAL,
            "iron gold golden copper tin lead silver bronze brass steel nickel aluminum aluminium zinc electrum"
                + " invar platinum titanium tungsten cobalt osmium iridium uranium uran thorium plutonium");
        put(MATERIALS, Category.METAL, GEMS);

        put(FOODS, Category.CRUNCHY_DRY, "cookie biscuit cracker pretzel chip crisp carrot potato");
        put(FOODS, Category.BOWL, "soup stew chowder porridge curry salad bowl");
        put(
            FOODS,
            Category.FRUIT,
            "fruit apple berry strawberry blueberry raspberry blackberry cranberry cherry grape pear peach plum"
                + " banana orange lemon lime melon mango pineapple kiwi coconut");
        put(
            FOODS,
            Category.MEAT,
            "meat beef steak pork bacon ham chicken turkey duck mutton lamb rabbit venison sausage jerky fish"
                + " shrimp crab squid");
    }

    /** Replaced in tests, where the ore dictionary can't load. */
    static Function<ItemStack, List<String>> oreNames = ModdedItemSounds::registeredOreNames;

    private ModdedItemSounds() {}

    /** The guessed family, or null to keep the generic cue. */
    static Category family(ItemStack stack) {
        Item item = stack.getItem();
        String registryName = Item.itemRegistry.getNameForObject(item);
        int colon = registryName == null ? -1 : registryName.indexOf(':');
        String modId = colon < 0 ? "" : registryName.substring(0, colon);
        List<String> unlocalized = words(unlocalizedName(stack), modId);
        List<String> registry = words(registryName == null ? null : registryName.substring(colon + 1), modId);
        if (item instanceof ItemFood food) return food(stack, food, unlocalized, registry);

        for (String oreName : oreNames.apply(stack)) {
            Category category = classify(words(oreName, ""));
            if (category != null) return category;
        }
        // The unlocalized name usually tells subtypes apart, the registry name doesn't.
        Category category = classify(unlocalized);
        return category == null ? classify(registry) : category;
    }

    /** The vanilla tool material that a mod's own one sounds like. */
    static String toolMaterial(String name) {
        List<String> words = words(name, "");
        for (String gem : GEMS.split(" ")) if (words.contains(gem)) return "diamond";
        Category material = last(MATERIALS, words);
        return material == Category.WOOD ? "wood" : material == Category.STONE ? "stone" : "iron";
    }

    private static Category food(ItemStack stack, ItemFood food, List<String> unlocalized, List<String> registry) {
        if (stack.getItemUseAction() == EnumAction.drink) return Category.POTION;
        Category category = last(FOODS, unlocalized);
        if (category == null) category = last(FOODS, registry);
        if (category != null) return category;
        return food.isWolfsFavoriteMeat() ? Category.MEAT : Category.FOOD_DRY;
    }

    private static List<String> registeredOreNames(ItemStack stack) {
        List<String> names = new ArrayList<>();
        for (int id : OreDictionary.getOreIDs(stack)) names.add(OreDictionary.getOreName(id));
        return names;
    }

    private static Category classify(List<String> words) {
        // Like vanilla's spawn eggs, whatever mob the rest of the name says.
        if (words.contains("spawn") && words.contains("egg")) return Category.WET_SLIPPERY;
        Category part = last(PARTS, words);
        if (part != null) return part;
        Category form = last(FORMS, words);
        Category material = last(MATERIALS, words);
        if (form == null) return material;
        if (material == null) return form;
        switch (form) {
            case METAL:
            case METAL_SHEETS:
            case TOOL:
                return material == Category.METAL ? form : material;
            case WOOD:
                return material;
            default:
                return form;
        }
    }

    private static Category last(Map<String, Category> families, List<String> words) {
        for (int i = words.size() - 1; i >= 0; i--) {
            String word = words.get(i);
            Category category = families.get(word);
            if (category == null && word.endsWith("ies"))
                category = families.get(word.substring(0, word.length() - 3) + "y");
            if (category == null && word.endsWith("es")) category = families.get(word.substring(0, word.length() - 2));
            if (category == null && word.endsWith("s")) category = families.get(word.substring(0, word.length() - 1));
            if (category != null) return category;
        }
        return null;
    }

    /** Lowercase words of a name, without leading segments that only repeat the mod id. */
    private static List<String> words(String name, String modId) {
        List<String> words = new ArrayList<>();
        if (name == null) return words;
        String[] segments = SEGMENT_BREAK.split(name);
        for (int i = 0; i < segments.length; i++) {
            // The last segment is the item's own name, even when the mod is named after it.
            if (i < segments.length - 1 && segments[i].equalsIgnoreCase(modId)) continue;
            for (String word : WORD_BREAK.split(segments[i])) {
                if (!word.isEmpty()) words.add(word.toLowerCase(Locale.ROOT));
            }
        }
        return words;
    }

    private static String unlocalizedName(ItemStack stack) {
        try {
            return stack.getUnlocalizedName();
        } catch (RuntimeException e) {
            return null; // Some mods index an array with invalid metadata here.
        }
    }

    private static void put(Map<String, Category> families, Category category, String words) {
        for (String word : words.split(" ")) families.put(word, category);
    }
}
