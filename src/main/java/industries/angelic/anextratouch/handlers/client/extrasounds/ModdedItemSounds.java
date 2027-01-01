package industries.angelic.anextratouch.handlers.client.extrasounds;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import industries.angelic.anextratouch.handlers.client.ItemSoundRegistry.Category;

/**
 * Inventory sound families for modded items that have no explicit event or built-in mapping.
 * These items used to fall through to the generic stone click.
 */
final class ModdedItemSounds {

    private ModdedItemSounds() {}

    static Category family(ItemStack stack) {
        Item item = stack.getItem();
        String registry = Item.itemRegistry.getNameForObject(item);
        String unlocalized = unlocalizedName(stack);
        String display = displayName(stack);
        Set<String> nameTokens = new LinkedHashSet<>();
        addTokens(nameTokens, unlocalized);
        addTokens(nameTokens, display);
        Set<String> tokens = new LinkedHashSet<>();
        addTokens(tokens, registry);
        tokens.addAll(nameTokens);
        String text = lower(registry) + ' ' + lower(unlocalized) + ' ' + lower(display);

        if (has(tokens, true, "yellowcake") || (has(tokens, false, "uranium", "uran") && has(tokens, false, "cake"))
            || containsAny(text, "yellowcake", "铀黄饼", "黄饼")) return Category.DUST;
        Category special = special(nameTokens, text);
        if (special != null) return special;
        if (has(
            tokens,
            false,
            "binder",
            "binders",
            "adhesive",
            "adhesives",
            "glue",
            "glues",
            "paste",
            "pastes",
            "gel",
            "gels",
            "resin",
            "resins")) return null;
        if (has(
            tokens,
            true,
            "clump",
            "clumps",
            "chunk",
            "chunks",
            "crushed",
            "crushedore",
            "rawore",
            "orechunk",
            "dirty",
            "dirtydust",
            "centrifuged",
            "purified") || has(tokens, false, "ore", "ores") || containsAny(text, "矿团", "矿块", "碎矿", "碎矿石", "粗矿", "污浊"))
            return Category.LOOSE_METAL;
        if (has(
            tokens,
            true,
            "dust",
            "dusts",
            "powder",
            "powders",
            "pulverized",
            "pulverised",
            "flour",
            "sawdust",
            "grit",
            "slag",
            "ash",
            "ashes",
            "salt",
            "sulfur",
            "sulphur",
            "saltpeter",
            "niter") || containsAny(text, "粉", "面粉", "木屑", "灰烬", "尘埃", "硫磺", "盐", "硝石", "炉渣")) return Category.DUST;

        Category material = material(tokens, text);
        if (has(
            tokens,
            true,
            "nugget",
            "nuggets",
            "pellet",
            "pellets",
            "bit",
            "bits",
            "screw",
            "screws",
            "bolt",
            "bolts",
            "rivet",
            "rivets",
            "spring",
            "springs",
            "coin",
            "coins",
            "shard",
            "shards",
            "wafer",
            "wafers",
            "wire",
            "wires",
            "cable",
            "cables",
            "circuit",
            "circuits",
            "processor",
            "processors",
            "chip",
            "chips",
            "card",
            "cards",
            "coil",
            "coils",
            "core",
            "cores",
            "cell",
            "cells",
            "terminal",
            "terminals",
            "pin",
            "pins",
            "contact",
            "contacts",
            "battery",
            "batteries",
            "capacitor",
            "capacitors",
            "module",
            "modules",
            "filter",
            "filters",
            "servo",
            "servos",
            "upgrade",
            "upgrades",
            "augment",
            "augments",
            "fragment",
            "fragments",
            "bullet",
            "bullets",
            "cannonball",
            "cannonballs",
            "shell",
            "shells",
            "electrode",
            "electrodes",
            "substrate",
            "substrates")
            || containsAny(
                text,
                "粒",
                "螺丝",
                "螺栓",
                "铆钉",
                "弹簧",
                "硬币",
                "金币",
                "银币",
                "铜币",
                "碎片",
                "晶片",
                "芯片",
                "导线",
                "电线",
                "线缆",
                "电缆",
                "电路",
                "处理器",
                "线圈",
                "核心",
                "终端",
                "触点",
                "电池",
                "电容",
                "模块",
                "过滤器",
                "升级",
                "伺服器",
                "子弹",
                "炮弹",
                "弹壳",
                "弹丸",
                "电极",
                "基片",
                "小撮"))
            return Category.METAL_BITS;

        if (has(
            tokens,
            false,
            "plate",
            "plates",
            "sheet",
            "sheets",
            "foil",
            "foils",
            "casing",
            "casings",
            "panel",
            "panels",
            "hull",
            "hulls",
            "frame",
            "frames",
            "chassis",
            "chassi",
            "housing",
            "housings",
            "grill",
            "grills") || containsAny(text, "金属板", "薄板", "板材", "板", "外壳", "面板", "框架", "机架"))
            return material == null ? Category.METAL_SHEETS : material;

        if (has(tokens, false, "stick", "sticks", "plank", "planks", "handle", "handles")) {
            if (material != null) return material;
            if (has(tokens, false, "obsidian") || containsAny(text, "黑曜石")) return Category.STONE;
            return metalMaterial(tokens) ? Category.METAL : Category.WOOD;
        }

        if (has(
            tokens,
            true,
            "tool",
            "tools",
            "hammer",
            "hammers",
            "mallet",
            "mallets",
            "wrench",
            "wrenches",
            "drill",
            "drills",
            "saw",
            "saws",
            "chainsaw",
            "chainsaws",
            "blade",
            "blades",
            "crowbar",
            "crowbars",
            "screwdriver",
            "screwdrivers",
            "trowel",
            "trowels",
            "spade",
            "spades",
            "shovel",
            "shovels",
            "pickaxe",
            "pickaxes",
            "axe",
            "axes",
            "hoe",
            "hoes",
            "sword",
            "swords",
            "knife",
            "knives",
            "dagger",
            "daggers",
            "spear",
            "spears",
            "javelin",
            "javelins",
            "halberd",
            "halberds",
            "battleaxe",
            "battleaxes",
            "machete",
            "machetes",
            "katana",
            "katanas",
            "rapier",
            "rapiers",
            "scythe",
            "scythes",
            "sickle",
            "sickles",
            "paxel",
            "mattock",
            "gun",
            "guns",
            "revolver",
            "revolvers",
            "rifle",
            "rifles",
            "musket",
            "muskets",
            "shotgun",
            "shotguns",
            "cannon",
            "cannons",
            "launcher",
            "launchers",
            "blunderbuss",
            "railgun",
            "railguns",
            "flamethrower",
            "chemthrower",
            "toolbox",
            "toolboxes")) return material == null ? Category.TOOL : material;

        if (has(
            tokens,
            true,
            "ingot",
            "ingots",
            "gear",
            "gears",
            "cog",
            "cogs",
            "rod",
            "rods",
            "alloy",
            "alloys",
            "gem",
            "gems",
            "crystal",
            "crystals",
            "quartz",
            "bar",
            "bars",
            "shaft",
            "shafts",
            "beam",
            "beams",
            "bearing",
            "bearings",
            "rotor",
            "rotors",
            "turbine",
            "turbines",
            "conduit",
            "conduits",
            "pipe",
            "pipes",
            "tube",
            "tubes",
            "duct",
            "ducts",
            "transmitter",
            "transmitters",
            "transporter",
            "transporters",
            "motor",
            "motors",
            "engine",
            "engines",
            "boiler",
            "boilers",
            "conductor",
            "conductors",
            "magnet",
            "magnets",
            "gunpart",
            "gunparts",
            "diamond",
            "diamonds",
            "emerald",
            "emeralds",
            "ruby",
            "rubies",
            "sapphire",
            "sapphires",
            "amethyst",
            "amethysts",
            "topaz",
            "jade",
            "opal",
            "peridot",
            "garnet",
            "onyx",
            "lapis")
            || containsAny(
                text,
                "锭",
                "齿轮",
                "棒",
                "杆",
                "晶体",
                "水晶",
                "宝石",
                "钻石",
                "绿宝石",
                "红宝石",
                "蓝宝石",
                "紫水晶",
                "黄玉",
                "翡翠",
                "蛋白石",
                "青金石",
                "合金",
                "轴",
                "转子",
                "涡轮",
                "石英",
                "管道",
                "导管",
                "马达",
                "发动机",
                "锅炉",
                "磁铁",
                "枪管",
                "握柄"))
            return material == null ? Category.METAL : material;

        if (material != null) return material;
        if (has(
            tokens,
            true,
            "iron",
            "gold",
            "golden",
            "copper",
            "brass",
            "bronze",
            "steel",
            "tin",
            "silver",
            "lead",
            "nickel",
            "platinum",
            "osmium",
            "aluminum",
            "aluminium",
            "electrum",
            "invar",
            "constantan",
            "enderium",
            "signalum",
            "lumium",
            "mithril",
            "mythril",
            "tungsten",
            "titanium",
            "cobalt",
            "chromium",
            "uranium",
            "uran",
            "plutonium",
            "thorium",
            "iridium",
            "rhodium",
            "ruthenium",
            "zinc",
            "cadmium",
            "bismuth",
            "antimony",
            "magnesium",
            "manganese",
            "vanadium",
            "gallium",
            "indium",
            "lithium",
            "neodymium",
            "draconium",
            "neutronium",
            "uran235",
            "uran238",
            "uran233",
            "mox",
            "carbon",
            "carbide")) {
            return has(tokens, true, "small", "tiny", "nugget", "bits", "pile", "piles") ? Category.METAL_BITS
                : Category.METAL;
        }

        return null;
    }

    private static boolean metalMaterial(Set<String> tokens) {
        return has(
            tokens,
            true,
            "iron",
            "gold",
            "golden",
            "copper",
            "brass",
            "bronze",
            "steel",
            "tin",
            "silver",
            "lead",
            "nickel",
            "platinum",
            "osmium",
            "aluminum",
            "aluminium",
            "electrum",
            "invar",
            "constantan",
            "enderium",
            "signalum",
            "lumium",
            "mithril",
            "mythril",
            "tungsten",
            "titanium",
            "cobalt",
            "chromium",
            "uranium",
            "uran",
            "plutonium",
            "thorium",
            "iridium",
            "rhodium",
            "ruthenium",
            "zinc",
            "cadmium",
            "bismuth",
            "antimony",
            "magnesium",
            "manganese",
            "vanadium",
            "gallium",
            "indium",
            "lithium",
            "neodymium",
            "draconium",
            "neutronium",
            "uran235",
            "uran238",
            "uran233",
            "mox",
            "carbon",
            "carbide");
    }

    private static Category special(Set<String> tokens, String text) {
        if (has(tokens, false, "ring", "rings") || containsAny(text, "戒指", "之戒")) return Category.RING;
        if (has(tokens, false, "amulet", "amulets", "pendant", "pendants", "necklace", "necklaces")
            || containsAny(text, "护符", "项链", "吊坠", "护身符")) return Category.AMULET;
        if (has(
            tokens,
            true,
            "paper",
            "papers",
            "blueprint",
            "blueprints",
            "schematic",
            "schematics",
            "scroll",
            "scrolls",
            "parchment",
            "parchments",
            "note",
            "notes",
            "letter",
            "letters",
            "journal",
            "journals",
            "book",
            "books",
            "manual",
            "manuals",
            "codex",
            "codices",
            "tome",
            "tomes",
            "pattern",
            "patterns",
            "template",
            "templates")
            || containsAny(
                text,
                "蓝图",
                "图纸",
                "卷轴",
                "羊皮纸",
                "纸张",
                "笔记",
                "日记",
                "信件",
                "书",
                "手册",
                "典籍",
                "手抄本",
                "辞典",
                "词典",
                "法典"))
            return Category.PAPER;
        if (has(tokens, false, "key", "keys") || containsAny(text, "钥匙")) return Category.KEYS;
        if (has(tokens, false, "arrow", "arrows", "dart", "darts") || containsAny(text, "箭矢")) return Category.ARROW;
        return food(tokens, text);
    }

    private static Category food(Set<String> tokens, String text) {
        if (has(tokens, false, "pocket", "pockets", "critter", "critters")) return null;
        if (has(tokens, false, "egg", "eggs")) return Category.EGG;
        if (containsAny(text, "蛋糕", "蛋挞", "蛋卷", "蛋饼", "煎蛋")) return Category.FOOD_DRY;
        if (containsAny(text, "蛋")) return Category.EGG;

        if (has(tokens, false, "fish", "fishes", "ham", "rib", "ribs")
            || has(
                tokens,
                true,
                "meat",
                "meats",
                "beef",
                "pork",
                "chicken",
                "mutton",
                "bacon",
                "steak",
                "sausage",
                "sausages",
                "salami",
                "jerky",
                "flesh",
                "venison",
                "turkey",
                "duck",
                "crab",
                "shrimp",
                "squid",
                "octopus",
                "lamb")
            || containsAny(
                text,
                "肉干",
                "肉丸",
                "肉排",
                "肉汤",
                "肉片",
                "牛肉",
                "猪肉",
                "鸡肉",
                "羊肉",
                "鱼肉",
                "兔肉",
                "鸭肉",
                "鱼干",
                "鱼片",
                "鲑鱼",
                "鳕鱼",
                "金枪鱼",
                "火腿",
                "培根",
                "香肠",
                "牛排",
                "猪排",
                "鸡排",
                "鱼排",
                "虾",
                "蟹",
                "鱿鱼",
                "章鱼"))
            return Category.MEAT;

        if (has(
            tokens,
            false,
            "fruit",
            "fruits",
            "apple",
            "apples",
            "berry",
            "berries",
            "pear",
            "pears",
            "banana",
            "bananas",
            "grape",
            "grapes",
            "melon",
            "melons",
            "strawberry",
            "strawberries",
            "blueberry",
            "blueberries",
            "raspberry",
            "raspberries",
            "blackberry",
            "blackberries",
            "cranberry",
            "cranberries",
            "mango",
            "mangoes",
            "mangos",
            "pineapple",
            "pineapples",
            "kiwi",
            "kiwis",
            "pomegranate",
            "coconut",
            "coconuts",
            "avocado",
            "avocados",
            "citrus")
            || containsAny(
                text,
                "苹果",
                "香蕉",
                "橙子",
                "葡萄",
                "西瓜",
                "甜瓜",
                "草莓",
                "蓝莓",
                "树莓",
                "黑莓",
                "蔓越莓",
                "芒果",
                "菠萝",
                "猕猴桃",
                "石榴",
                "椰子",
                "鳄梨",
                "牛油果",
                "浆果",
                "水果"))
            return Category.FRUIT;

        if (has(
            tokens,
            false,
            "salad",
            "salads",
            "soup",
            "soups",
            "stew",
            "stews",
            "chowder",
            "chowders",
            "porridge",
            "gruel",
            "curry",
            "curries",
            "bowl",
            "bowls") || containsAny(text, "汤", "炖", "粥", "咖喱", "沙拉", "碗")) return Category.BOWL;

        if (has(
            tokens,
            false,
            "cookie",
            "cookies",
            "biscuit",
            "biscuits",
            "cracker",
            "crackers",
            "pretzel",
            "pretzels",
            "chips",
            "crisps") || containsAny(text, "饼干", "曲奇", "脆片", "薯片", "脆饼", "椒盐卷饼")) return Category.CRUNCHY_DRY;

        if (has(
            tokens,
            false,
            "meal",
            "meals",
            "dish",
            "dishes",
            "bread",
            "breads",
            "bun",
            "buns",
            "toast",
            "bagel",
            "bagels",
            "baguette",
            "baguettes",
            "dough",
            "pastry",
            "pastries",
            "cake",
            "cakes",
            "pie",
            "pies",
            "donut",
            "donuts",
            "doughnut",
            "doughnuts",
            "muffin",
            "muffins",
            "cupcake",
            "cupcakes",
            "brownie",
            "brownies",
            "pancake",
            "pancakes",
            "waffle",
            "waffles",
            "pizza",
            "pizzas",
            "sandwich",
            "sandwiches",
            "burger",
            "burgers",
            "noodle",
            "noodles",
            "pasta")
            || containsAny(
                text,
                "食物",
                "食品",
                "料理",
                "快餐",
                "麦片",
                "燕麦",
                "面包",
                "吐司",
                "馒头",
                "包子",
                "糕点",
                "蛋糕",
                "馅饼",
                "披萨",
                "甜甜圈",
                "松饼",
                "煎饼",
                "华夫",
                "三明治",
                "汉堡",
                "面团",
                "面条",
                "意大利面"))
            return Category.FOOD_DRY;

        return null;
    }

    private static Category material(Set<String> tokens, String text) {
        if (has(
            tokens,
            false,
            "wood",
            "wooden",
            "plank",
            "planks",
            "log",
            "logs",
            "timber",
            "bamboo",
            "oak",
            "spruce",
            "birch",
            "jungle",
            "acacia",
            "darkoak",
            "waterwheel",
            "waterwheels") || containsAny(text, "木", "竹", "水车")) return Category.WOOD;
        if (has(
            tokens,
            false,
            "stone",
            "cobble",
            "cobblestone",
            "rock",
            "flint",
            "slate",
            "basalt",
            "marble",
            "granite",
            "diorite",
            "andesite",
            "endstone",
            "netherrack")
            || containsAny(text, "石头", "圆石", "石质", "石材", "石制", "燧石", "大理石", "花岗岩", "玄武岩", "板岩", "安山岩", "闪长岩"))
            return Category.STONE;
        if (has(
            tokens,
            false,
            "silicon",
            "silicons",
            "plastic",
            "plastics",
            "rubber",
            "rubbers",
            "silicone",
            "hdpe",
            "ldpe",
            "ptfe",
            "polyethylene",
            "nylon",
            "ceramic",
            "ceramics",
            "blank",
            "blanks") || containsAny(text, "硅", "塑料", "橡胶", "硅胶", "陶瓷", "尼龙", "聚乙烯")) return Category.PIECE;
        if (has(
            tokens,
            false,
            "leather",
            "leathers",
            "cloth",
            "cloths",
            "wool",
            "string",
            "hide",
            "silk",
            "wing",
            "wings",
            "glider",
            "gliders",
            "hangglider",
            "hanggliders",
            "fiber",
            "fibers",
            "fibre",
            "fibres",
            "hemp",
            "hemps") || containsAny(text, "皮革", "布料", "布匹", "布制", "棉布", "帆布", "麻布", "滑翔翼", "翅膀"))
            return Category.LEATHER;
        return null;
    }

    private static boolean has(Set<String> tokens, boolean allowSuffix, String... words) {
        for (String token : tokens) {
            for (String word : words) {
                if (token.equals(word)) return true;
                if (allowSuffix && token.length() > word.length() && token.endsWith(word)) return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) return true;
        }
        return false;
    }

    private static void addTokens(Set<String> tokens, String raw) {
        if (raw == null) return;
        for (String part : raw.split("[^A-Za-z0-9]+")) {
            if (part.isEmpty()) continue;
            String split = part.replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ")
                .replaceAll("(?<=[A-Z])(?=[A-Z][a-z])", " ");
            for (String word : split.split(" ")) {
                if (!word.isEmpty()) tokens.add(word.toLowerCase(Locale.ROOT));
            }
        }
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String unlocalizedName(ItemStack stack) {
        try {
            return stack.getUnlocalizedName();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String displayName(ItemStack stack) {
        try {
            return stack.getDisplayName();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
