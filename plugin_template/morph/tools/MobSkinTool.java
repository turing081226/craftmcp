import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Builds mob-themed player skins for MobMorph and gets them signed so the vanilla client accepts them.
 *
 * <p>The vanilla client only shows skins hosted on textures.minecraft.net with a Mojang signature, so a
 * server cannot send arbitrary PNGs. This tool (1) paints a 64x64 player skin for every mob from the
 * mob's own texture in the client jar, by mapping the mob model's boxes (head, body, arm, leg) face by
 * face onto the player skin layout, and (2) uploads each PNG to MineSkin, which returns the signed
 * {@code textures} value MobMorph applies with Paper's {@code Player#setPlayerProfile}.
 *
 * <pre>
 * java plugin_template/morph/tools/MobSkinTool.java render [--client-jar PATH] [--out DIR] [--only a,b]
 * java plugin_template/morph/tools/MobSkinTool.java sign --key KEY [--in DIR] [--yml FILE] [--only a,b] [--force]
 * </pre>
 * Run from the repository root. Java 17+, no dependencies. The MineSkin key can also come from the
 * MINESKIN_API_KEY environment variable (create one at https://account.mineskin.org/keys).
 */
public final class MobSkinTool {
    private static final String TEX = "assets/minecraft/textures/entity/";
    private static final String DEFAULT_OUT = "plugin_template/morph/skins";
    private static final String DEFAULT_YML = "plugin_template/morph/src/main/resources/skins.yml";

    // ------------------------------------------------------------------ model

    /** A model box at texture offset (u, v) with size w x h x d, in texture pixels (vanilla box UV). */
    record Box(int u, int v, int w, int h, int d) {
        /** Faces in the order top, bottom, right, front, left, back: {x, y, width, height}. */
        int[][] faces() {
            if (d == 0) { // a flat patch: every face samples the same w x h square at (u, v)
                int[] f = {u, v, w, h};
                return new int[][] {f, f, f, f, f, f};
            }
            return new int[][] {
                    {u + d, v, w, d},
                    {u + d + w, v, w, d},
                    {u, v + d, d, h},
                    {u + d, v + d, w, h},
                    {u + d + w, v + d, d, h},
                    {u + d + w + d, v + d, w, h}};
        }
    }

    /** Copies a rectangle of the mob texture (texture pixels) onto the skin (skin pixels). */
    record Decal(int sx, int sy, int w, int h, int dx, int dy) {}

    /** A second texture drawn on the skin's outer layer (hat, jacket, sleeves, pants). */
    record Overlay(String texture, Box head, Box body, Box arm, Box leg) {}

    static final class Spec {
        final String texture;
        final List<String> layers = new ArrayList<>();
        Box head, body, arm, leg;
        Box hat, jacket, sleeve, pants;
        Overlay overlay;
        final List<Decal> decals = new ArrayList<>();

        Spec(String texture) {
            this.texture = texture;
        }

        Spec parts(Box head, Box body, Box arm, Box leg) {
            this.head = head;
            this.body = body;
            this.arm = arm;
            this.leg = leg;
            return this;
        }

        Spec outer(Box hat, Box jacket, Box sleeve, Box pants) {
            this.hat = hat;
            this.jacket = jacket;
            this.sleeve = sleeve;
            this.pants = pants;
            return this;
        }

        Spec layer(String texture) {
            layers.add(texture);
            return this;
        }

        Spec overlay(Overlay overlay) {
            this.overlay = overlay;
            return this;
        }

        Spec decal(int sx, int sy, int w, int h, int dx, int dy) {
            decals.add(new Decal(sx, sy, w, h, dx, dy));
            return this;
        }
    }

    static Box box(int u, int v, int w, int h, int d) {
        return new Box(u, v, w, h, d);
    }

    // Player skin layout (classic, 4 px arms).
    static final Box P_HEAD = box(0, 0, 8, 8, 8), P_HAT = box(32, 0, 8, 8, 8);
    static final Box P_BODY = box(16, 16, 8, 12, 4), P_JACKET = box(16, 32, 8, 12, 4);
    static final Box P_RARM = box(40, 16, 4, 12, 4), P_RSLEEVE = box(40, 32, 4, 12, 4);
    static final Box P_LARM = box(32, 48, 4, 12, 4), P_LSLEEVE = box(48, 48, 4, 12, 4);
    static final Box P_RLEG = box(0, 16, 4, 12, 4), P_RPANTS = box(0, 32, 4, 12, 4);
    static final Box P_LLEG = box(16, 48, 4, 12, 4), P_LPANTS = box(0, 48, 4, 12, 4);
    /** Skin position of the head's front face (where decals such as noses go). */
    static final int FACE_X = 8, FACE_Y = 8;

    static Spec playerLayout(String texture, Box head) {
        return new Spec(texture).parts(head, P_BODY, P_RARM, P_RLEG).outer(P_HAT, P_JACKET, P_RSLEEVE, P_RPANTS);
    }

    static Spec villagerLike(String texture, Box arm) {
        return new Spec(texture)
                .parts(box(0, 0, 8, 10, 8), box(16, 20, 8, 12, 6), arm, box(0, 22, 4, 12, 4))
                .outer(null, box(0, 38, 8, 12, 6), null, null)
                .decal(26, 2, 2, 4, FACE_X + 3, FACE_Y + 4);
    }

    static Spec skeleton(String texture) {
        return new Spec(texture)
                .parts(box(0, 0, 8, 8, 8), box(16, 16, 8, 12, 4), box(40, 16, 2, 12, 2), box(0, 16, 2, 12, 2))
                .outer(box(32, 0, 8, 8, 8), null, null, null);
    }

    static Spec horse(String texture) {
        return new Spec(texture).parts(box(0, 13, 6, 5, 7), box(0, 32, 14, 10, 22), box(48, 21, 4, 11, 4), box(48, 21, 4, 11, 4));
    }

    static Spec llama(String texture) {
        return new Spec(texture).parts(box(0, 14, 8, 8, 6), box(29, 0, 12, 18, 10), box(29, 29, 4, 12, 4), box(29, 29, 4, 14, 4));
    }

    /** Mob texture and model boxes per Bukkit EntityType name. Missing parts use an auto-picked patch. */
    static Map<String, Spec> specs() {
        Map<String, Spec> s = new TreeMap<>();
        Box head8 = box(0, 0, 8, 8, 8);
        Box piglinHead = box(0, 0, 10, 8, 8);

        s.put("zombie", playerLayout(TEX + "zombie/zombie.png", head8));
        s.put("giant", playerLayout(TEX + "zombie/zombie.png", head8));
        s.put("husk", playerLayout(TEX + "zombie/husk.png", head8));
        s.put("drowned", playerLayout(TEX + "zombie/drowned.png", head8)
                .overlay(new Overlay(TEX + "zombie/drowned_outer_layer.png", head8, P_BODY, P_RARM, P_RLEG)));
        s.put("piglin", playerLayout(TEX + "piglin/piglin.png", piglinHead));
        s.put("piglin_brute", playerLayout(TEX + "piglin/piglin_brute.png", piglinHead));
        s.put("zombified_piglin", playerLayout(TEX + "piglin/zombified_piglin.png", piglinHead));

        s.put("skeleton", skeleton(TEX + "skeleton/skeleton.png"));
        s.put("wither_skeleton", skeleton(TEX + "skeleton/wither_skeleton.png"));
        s.put("stray", skeleton(TEX + "skeleton/stray.png")
                .overlay(new Overlay(TEX + "skeleton/stray_overlay.png", head8, P_BODY, P_RARM, P_RLEG)));

        s.put("creeper", new Spec(TEX + "creeper/creeper.png")
                .parts(head8, box(16, 16, 8, 12, 4), box(0, 16, 4, 6, 4), box(0, 16, 4, 6, 4)));
        s.put("enderman", new Spec(TEX + "enderman/enderman.png").layer(TEX + "enderman/enderman_eyes.png")
                .parts(head8, box(32, 16, 8, 12, 4), box(56, 0, 2, 12, 2), box(56, 0, 2, 12, 2)));
        s.put("spider", new Spec(TEX + "spider/spider.png").layer(TEX + "spider_eyes.png")
                .parts(box(32, 4, 8, 8, 8), box(0, 12, 10, 8, 12), box(0, 0, 6, 6, 6), box(0, 0, 6, 6, 6)));
        s.put("cave_spider", new Spec(TEX + "spider/cave_spider.png").layer(TEX + "spider_eyes.png")
                .parts(box(32, 4, 8, 8, 8), box(0, 12, 10, 8, 12), box(0, 0, 6, 6, 6), box(0, 0, 6, 6, 6)));
        s.put("blaze", new Spec(TEX + "blaze.png").parts(head8, head8, box(0, 16, 2, 8, 2), box(0, 16, 2, 8, 2)));

        s.put("pig", new Spec(TEX + "pig/pig.png")
                .parts(head8, box(28, 8, 10, 16, 8), box(0, 16, 4, 6, 4), box(0, 16, 4, 6, 4))
                .decal(17, 17, 4, 3, FACE_X + 2, FACE_Y + 4));
        s.put("cow", new Spec(TEX + "cow/cow.png")
                .parts(box(0, 0, 8, 8, 6), box(18, 4, 12, 18, 10), box(0, 16, 4, 12, 4), box(0, 16, 4, 12, 4)));
        s.put("mushroom_cow", new Spec(TEX + "cow/red_mooshroom.png")
                .parts(box(0, 0, 8, 8, 6), box(18, 4, 12, 18, 10), box(0, 16, 4, 12, 4), box(0, 16, 4, 12, 4)));
        s.put("sheep", new Spec(TEX + "sheep/sheep.png")
                .parts(box(0, 0, 6, 6, 8), box(28, 8, 8, 16, 6), box(0, 16, 4, 12, 4), box(0, 16, 4, 12, 4))
                .overlay(new Overlay(TEX + "sheep/sheep_fur.png", null, box(28, 8, 8, 16, 6), box(0, 16, 4, 6, 4), box(0, 16, 4, 6, 4))));
        s.put("chicken", new Spec(TEX + "chicken.png")
                .parts(box(0, 0, 4, 6, 3), box(0, 9, 6, 8, 6), box(0, 9, 6, 8, 6), box(26, 0, 3, 5, 3))
                .decal(16, 2, 4, 2, FACE_X + 2, FACE_Y + 4)
                .decal(16, 6, 2, 2, FACE_X + 3, FACE_Y + 6));
        s.put("wolf", new Spec(TEX + "wolf/wolf.png")
                .parts(box(0, 0, 6, 6, 4), box(18, 14, 6, 9, 6), box(0, 18, 2, 8, 2), box(0, 18, 2, 8, 2))
                .outer(null, box(21, 0, 8, 6, 7), null, null)
                .decal(4, 14, 3, 3, FACE_X + 2, FACE_Y + 4));
        s.put("cat", new Spec(TEX + "cat/tabby.png")
                .parts(box(0, 0, 5, 4, 5), box(20, 0, 4, 16, 6), box(40, 0, 2, 10, 2), box(8, 13, 2, 6, 2))
                .decal(2, 26, 3, 2, FACE_X + 2, FACE_Y + 5));
        s.put("ocelot", new Spec(TEX + "cat/ocelot.png")
                .parts(box(0, 0, 5, 4, 5), box(20, 0, 4, 16, 6), box(40, 0, 2, 10, 2), box(8, 13, 2, 6, 2))
                .decal(2, 26, 3, 2, FACE_X + 2, FACE_Y + 5));
        s.put("fox", new Spec(TEX + "fox/fox.png")
                .parts(box(1, 5, 8, 6, 6), box(24, 15, 6, 11, 6), box(13, 24, 2, 6, 2), box(13, 24, 2, 6, 2))
                .decal(9, 21, 4, 2, FACE_X + 2, FACE_Y + 5));
        s.put("polar_bear", new Spec(TEX + "bear/polarbear.png")
                .parts(box(0, 0, 7, 7, 7), box(0, 19, 14, 14, 11), box(50, 22, 4, 10, 8), box(50, 22, 4, 10, 8))
                .decal(3, 47, 5, 3, FACE_X + 1, FACE_Y + 5));
        s.put("panda", new Spec(TEX + "panda/panda.png")
                .parts(box(0, 6, 13, 10, 9), box(0, 25, 19, 26, 13), box(40, 0, 6, 9, 6), box(40, 0, 6, 9, 6)));
        s.put("iron_golem", new Spec(TEX + "iron_golem/iron_golem.png")
                .parts(box(0, 0, 8, 10, 8), box(0, 40, 18, 12, 11), box(60, 21, 4, 12, 6), box(37, 0, 6, 16, 5))
                .decal(26, 2, 2, 4, FACE_X + 3, FACE_Y + 4));
        s.put("snowman", new Spec(TEX + "snow_golem.png")
                .parts(head8, box(0, 16, 10, 10, 10), box(0, 16, 10, 10, 10), box(0, 36, 12, 12, 12)));

        s.put("villager", villagerLike(TEX + "villager/villager.png", box(44, 22, 4, 8, 4)).layer(TEX + "villager/type/plains.png"));
        s.put("wandering_trader", villagerLike(TEX + "wandering_trader.png", box(44, 22, 4, 8, 4)));
        s.put("witch", villagerLike(TEX + "witch.png", box(44, 22, 4, 8, 4)));
        s.put("zombie_villager", villagerLike(TEX + "zombie_villager/zombie_villager.png", box(44, 22, 4, 12, 4))
                .layer(TEX + "zombie_villager/type/plains.png"));
        for (String illager : List.of("vindicator", "evoker", "pillager", "illusioner")) {
            s.put(illager, villagerLike(TEX + "illager/" + illager + ".png", box(40, 46, 4, 12, 4)));
        }

        s.put("slime", new Spec(TEX + "slime/slime.png")
                .parts(box(0, 16, 6, 6, 6), box(0, 16, 6, 6, 6), box(0, 16, 6, 6, 6), box(0, 16, 6, 6, 6))
                .decal(34, 2, 2, 2, FACE_X + 1, FACE_Y + 2)
                .decal(34, 6, 2, 2, FACE_X + 5, FACE_Y + 2)
                .decal(33, 9, 1, 1, FACE_X + 4, FACE_Y + 5));
        s.put("magma_cube", new Spec(TEX + "slime/magmacube.png"));
        s.put("squid", new Spec(TEX + "squid/squid.png")
                .parts(box(0, 0, 12, 16, 12), box(0, 0, 12, 16, 12), box(48, 0, 2, 12, 2), box(48, 0, 2, 12, 2)));
        s.put("glow_squid", new Spec(TEX + "squid/glow_squid.png")
                .parts(box(0, 0, 12, 16, 12), box(0, 0, 12, 16, 12), box(48, 0, 2, 12, 2), box(48, 0, 2, 12, 2)));
        Box ghast = box(0, 0, 16, 16, 16);
        s.put("ghast", new Spec(TEX + "ghast/ghast.png").parts(ghast, ghast, ghast, ghast));
        Box guardian = box(0, 0, 12, 12, 16);
        s.put("guardian", new Spec(TEX + "guardian.png").parts(guardian, guardian, guardian, guardian)
                .decal(9, 1, 2, 2, FACE_X + 3, FACE_Y + 3));
        s.put("elder_guardian", new Spec(TEX + "guardian_elder.png").parts(guardian, guardian, guardian, guardian)
                .decal(9, 1, 2, 2, FACE_X + 3, FACE_Y + 3));
        s.put("shulker", new Spec(TEX + "shulker/shulker.png")
                .parts(box(0, 52, 6, 6, 6), box(0, 0, 16, 12, 16), box(0, 28, 16, 8, 16), box(0, 28, 16, 8, 16)));
        s.put("strider", new Spec(TEX + "strider/strider.png")
                .parts(box(0, 0, 16, 14, 16), box(0, 0, 16, 14, 16), box(0, 32, 4, 16, 4), box(0, 32, 4, 16, 4)));
        s.put("warden", new Spec(TEX + "warden/warden.png")
                .parts(box(0, 32, 16, 16, 10), box(0, 0, 18, 21, 11), box(44, 50, 8, 12, 8), box(76, 48, 6, 13, 6)));
        s.put("ravager", new Spec(TEX + "illager/ravager.png")
                .parts(box(0, 0, 16, 20, 16), box(0, 55, 14, 16, 20), box(96, 0, 8, 12, 8), box(96, 0, 8, 12, 8)));
        s.put("hoglin", new Spec(TEX + "hoglin/hoglin.png")
                .parts(box(61, 1, 14, 6, 19), box(1, 1, 16, 14, 26), box(66, 42, 6, 14, 6), box(66, 42, 6, 14, 6)));
        s.put("zoglin", new Spec(TEX + "hoglin/zoglin.png")
                .parts(box(61, 1, 14, 6, 19), box(1, 1, 16, 14, 26), box(66, 42, 6, 14, 6), box(66, 42, 6, 14, 6)));
        s.put("wither", new Spec(TEX + "wither/wither.png")
                .parts(head8, box(0, 22, 3, 10, 3), box(0, 22, 3, 10, 3), box(0, 22, 3, 10, 3)));
        s.put("ender_dragon", new Spec(TEX + "enderdragon/dragon.png").layer(TEX + "enderdragon/dragon_eyes.png")
                .parts(box(112, 30, 16, 16, 16), box(0, 0, 24, 24, 64), null, null));
        s.put("bat", new Spec(TEX + "bat.png")
                .parts(box(0, 0, 6, 6, 6), box(0, 16, 6, 12, 6), box(0, 16, 6, 12, 6), box(0, 16, 6, 12, 6)));
        s.put("dolphin", new Spec(TEX + "dolphin.png").parts(box(0, 0, 8, 7, 6), box(22, 0, 8, 7, 13), null, null));
        s.put("parrot", new Spec(TEX + "parrot/parrot_red_blue.png")
                .parts(box(2, 2, 2, 3, 2), box(2, 8, 3, 6, 3), box(2, 8, 3, 6, 3), box(2, 8, 3, 6, 3)));
        s.put("allay", new Spec(TEX + "allay/allay.png").parts(box(0, 0, 5, 5, 5), null, null, null));
        s.put("vex", new Spec(TEX + "illager/vex.png").parts(box(0, 0, 5, 5, 5), null, null, null));
        s.put("rabbit", new Spec(TEX + "rabbit/brown.png").parts(box(32, 0, 5, 4, 5), null, null, null));

        s.put("horse", horse(TEX + "horse/horse_brown.png"));
        s.put("donkey", horse(TEX + "horse/donkey.png"));
        s.put("mule", horse(TEX + "horse/mule.png"));
        s.put("skeleton_horse", horse(TEX + "horse/horse_skeleton.png"));
        s.put("zombie_horse", horse(TEX + "horse/horse_zombie.png"));
        s.put("llama", llama(TEX + "llama/creamy.png"));
        s.put("trader_llama", llama(TEX + "llama/brown.png").layer(TEX + "llama/decor/trader_llama.png"));

        // Texture only: every part uses an automatically picked, detailed patch of the mob's texture.
        s.put("axolotl", new Spec(TEX + "axolotl/axolotl_lucy.png"));
        s.put("bee", new Spec(TEX + "bee/bee.png"));
        s.put("camel", new Spec(TEX + "camel/camel.png"));
        s.put("cod", new Spec(TEX + "fish/cod.png"));
        s.put("endermite", new Spec(TEX + "endermite.png"));
        s.put("frog", new Spec(TEX + "frog/temperate_frog.png"));
        s.put("goat", new Spec(TEX + "goat/goat.png"));
        s.put("phantom", new Spec(TEX + "phantom.png"));
        s.put("pufferfish", new Spec(TEX + "fish/pufferfish.png"));
        s.put("salmon", new Spec(TEX + "fish/salmon.png"));
        s.put("silverfish", new Spec(TEX + "silverfish.png"));
        s.put("sniffer", new Spec(TEX + "sniffer/sniffer.png"));
        s.put("tadpole", new Spec(TEX + "tadpole/tadpole.png"));
        s.put("tropical_fish", new Spec(TEX + "fish/tropical_a.png"));
        s.put("turtle", new Spec(TEX + "turtle/big_sea_turtle.png"));
        return s;
    }

    // --------------------------------------------------------------- render

    static BufferedImage render(ZipFile jar, Spec spec) throws IOException {
        BufferedImage tex = argb(read(jar, spec.texture));
        for (String layer : spec.layers) {
            BufferedImage over = read(jar, layer);
            if (over == null) continue;
            Graphics2D g = tex.createGraphics();
            g.drawImage(over, 0, 0, tex.getWidth(), tex.getHeight(), null);
            g.dispose();
        }
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Box patch = bestPatch(tex);

        copyBox(tex, or(spec.head, patch), skin, P_HEAD);
        copyBox(tex, or(spec.body, patch), skin, P_BODY);
        copyBox(tex, or(spec.arm, patch), skin, P_RARM);
        copyBox(tex, or(spec.arm, patch), skin, P_LARM);
        copyBox(tex, or(spec.leg, patch), skin, P_RLEG);
        copyBox(tex, or(spec.leg, patch), skin, P_LLEG);
        for (Decal decal : spec.decals) {
            for (int y = 0; y < decal.h; y++) {
                for (int x = 0; x < decal.w; x++) {
                    int argb = pixel(tex, decal.sx + x, decal.sy + y);
                    if ((argb >>> 24) != 0) skin.setRGB(decal.dx + x, decal.dy + y, argb);
                }
            }
        }
        // The client forces the base layer opaque, so transparent pixels would turn black.
        for (Box part : List.of(P_HEAD, P_BODY, P_RARM, P_LARM, P_RLEG, P_LLEG)) fillHoles(skin, part);

        if (spec.hat != null) copyBox(tex, spec.hat, skin, P_HAT);
        if (spec.jacket != null) copyBox(tex, spec.jacket, skin, P_JACKET);
        if (spec.sleeve != null) {
            copyBox(tex, spec.sleeve, skin, P_RSLEEVE);
            copyBox(tex, spec.sleeve, skin, P_LSLEEVE);
        }
        if (spec.pants != null) {
            copyBox(tex, spec.pants, skin, P_RPANTS);
            copyBox(tex, spec.pants, skin, P_LPANTS);
        }
        if (spec.overlay != null) {
            BufferedImage over = argb(read(jar, spec.overlay.texture()));
            if (over != null) {
                Overlay o = spec.overlay;
                if (o.head() != null) copyBox(over, o.head(), skin, P_HAT);
                if (o.body() != null) copyBox(over, o.body(), skin, P_JACKET);
                if (o.arm() != null) {
                    copyBox(over, o.arm(), skin, P_RSLEEVE);
                    copyBox(over, o.arm(), skin, P_LSLEEVE);
                }
                if (o.leg() != null) {
                    copyBox(over, o.leg(), skin, P_RPANTS);
                    copyBox(over, o.leg(), skin, P_LPANTS);
                }
            }
        }
        return skin;
    }

    static Box or(Box box, Box fallback) {
        return box != null ? box : fallback;
    }

    /** Scales each face of {@code from} (mob texture) onto the matching face of {@code to} (skin). */
    static void copyBox(BufferedImage tex, Box from, BufferedImage skin, Box to) {
        int[][] src = from.faces();
        int[][] dst = to.faces();
        for (int f = 0; f < 6; f++) {
            int[] s = src[f], d = dst[f];
            if (s[2] <= 0 || s[3] <= 0) continue;
            for (int y = 0; y < d[3]; y++) {
                for (int x = 0; x < d[2]; x++) {
                    int sx = s[0] + x * s[2] / d[2];
                    int sy = s[1] + y * s[3] / d[3];
                    skin.setRGB(d[0] + x, d[1] + y, pixel(tex, sx, sy));
                }
            }
        }
    }

    /** Fills transparent pixels of each face with that face's (or the part's) average opaque colour. */
    static void fillHoles(BufferedImage skin, Box part) {
        int partColor = average(skin, part.faces());
        for (int[] face : part.faces()) {
            int color = average(skin, new int[][] {face});
            if (color == 0) color = partColor != 0 ? partColor : 0xFF808080;
            for (int y = face[1]; y < face[1] + face[3]; y++) {
                for (int x = face[0]; x < face[0] + face[2]; x++) {
                    if ((skin.getRGB(x, y) >>> 24) < 128) skin.setRGB(x, y, color);
                    else skin.setRGB(x, y, skin.getRGB(x, y) | 0xFF000000);
                }
            }
        }
    }

    static int average(BufferedImage image, int[][] faces) {
        long r = 0, g = 0, b = 0, n = 0;
        for (int[] face : faces) {
            for (int y = face[1]; y < face[1] + face[3]; y++) {
                for (int x = face[0]; x < face[0] + face[2]; x++) {
                    int c = image.getRGB(x, y);
                    if ((c >>> 24) < 128) continue;
                    r += (c >> 16) & 0xFF;
                    g += (c >> 8) & 0xFF;
                    b += c & 0xFF;
                    n++;
                }
            }
        }
        if (n == 0) return 0;
        return 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }

    /**
     * Picks the most detailed fully opaque 8x8 area of the texture, used as a 8x8x8 box for parts a mob
     * spec does not define. Every face of that box then samples a real, detailed piece of the mob.
     */
    static Box bestPatch(BufferedImage tex) {
        int size = 8;
        double best = -1;
        int bx = 0, by = 0;
        for (int y = 0; y + size <= tex.getHeight(); y += 2) {
            for (int x = 0; x + size <= tex.getWidth(); x += 2) {
                double sum = 0, sq = 0;
                boolean opaque = true;
                for (int j = 0; j < size && opaque; j++) {
                    for (int i = 0; i < size; i++) {
                        int c = tex.getRGB(x + i, y + j);
                        if ((c >>> 24) < 200) {
                            opaque = false;
                            break;
                        }
                        double l = 0.3 * ((c >> 16) & 0xFF) + 0.59 * ((c >> 8) & 0xFF) + 0.11 * (c & 0xFF);
                        sum += l;
                        sq += l * l;
                    }
                }
                if (!opaque) continue;
                double n = size * size, variance = sq / n - (sum / n) * (sum / n);
                // Prefer texture-rich areas, but not noisy extremes such as eyes.
                double score = Math.min(variance, 900);
                if (score > best) {
                    best = score;
                    bx = x;
                    by = y;
                }
            }
        }
        return new Box(bx, by, size, size, 0);
    }

    static int pixel(BufferedImage image, int x, int y) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) return 0;
        return image.getRGB(x, y);
    }

    static BufferedImage argb(BufferedImage image) {
        if (image == null) return null;
        BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return copy;
    }

    static BufferedImage read(ZipFile jar, String path) throws IOException {
        ZipEntry entry = jar.getEntry(path);
        if (entry == null) return null;
        try (InputStream in = jar.getInputStream(entry)) {
            return ImageIO.read(in);
        }
    }

    // ----------------------------------------------------------- preview

    /** A contact sheet of every skin, 4x scaled, so the results can be checked at a glance. */
    static void writeSheet(Map<String, BufferedImage> skins, Path file) throws IOException {
        int cell = 64 * 4, label = 18, columns = 8;
        int rows = (skins.size() + columns - 1) / columns;
        BufferedImage sheet = new BufferedImage(columns * cell, rows * (cell + label), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(new Color(0x2B2B2B));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        int i = 0;
        for (Map.Entry<String, BufferedImage> entry : skins.entrySet()) {
            int x = (i % columns) * cell, y = (i / columns) * (cell + label);
            g.setColor(new Color(0x3C3F41));
            g.fillRect(x + 2, y + label, cell - 4, cell - 4);
            g.drawImage(entry.getValue(), x, y + label, cell, cell, null);
            g.setColor(Color.WHITE);
            g.drawString(entry.getKey(), x + 4, y + 14);
            i++;
        }
        g.dispose();
        ImageIO.write(sheet, "png", file.toFile());
    }

    // ------------------------------------------------------------- signing

    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    static final String USER_AGENT = "MobMorph-SkinTool/1.0";

    /** Uploads one PNG to MineSkin (v2 queue API) and returns {value, signature}. */
    static String[] sign(Path png, String name, String key) throws IOException, InterruptedException {
        String boundary = "----MobMorph" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        field(body, boundary, "variant", "classic");
        field(body, boundary, "visibility", "unlisted");
        field(body, boundary, "name", name.length() > 20 ? name.substring(0, 20) : name);
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                + ".png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(Files.readAllBytes(png));
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        for (int attempt = 0; attempt < 6; attempt++) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.mineskin.org/v2/queue"))
                    .header("User-Agent", USER_AGENT)
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .timeout(Duration.ofSeconds(60))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            String json = response.body();
            if (response.statusCode() == 429) {
                long wait = number(json, "\"relative\"\\s*:\\s*(\\d+)", 5000);
                System.out.println("  rate limited, waiting " + wait + " ms");
                Thread.sleep(wait + 250);
                continue;
            }
            if (response.statusCode() != 200 && response.statusCode() != 202) {
                throw new IOException("MineSkin HTTP " + response.statusCode() + ": " + abbreviate(json));
            }
            String[] signed = texture(json);
            if (signed != null) return signed;
            String jobId = string(json, "\"job\"\\s*:\\s*\\{[^}]*?\"id\"\\s*:\\s*\"([^\"]+)\"");
            if (jobId == null) throw new IOException("MineSkin: no job id in " + abbreviate(json));
            return poll(jobId, key);
        }
        throw new IOException("MineSkin: still rate limited after several attempts");
    }

    static String[] poll(String jobId, String key) throws IOException, InterruptedException {
        for (int i = 0; i < 120; i++) {
            Thread.sleep(1500);
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.mineskin.org/v2/queue/" + jobId))
                    .header("User-Agent", USER_AGENT)
                    .header("Authorization", "Bearer " + key)
                    .timeout(Duration.ofSeconds(30))
                    .GET().build();
            String json = HTTP.send(request, HttpResponse.BodyHandlers.ofString()).body();
            String status = string(json, "\"status\"\\s*:\\s*\"([a-z]+)\"");
            if ("failed".equals(status)) throw new IOException("MineSkin job failed: " + abbreviate(json));
            String[] signed = texture(json);
            if (signed != null) return signed;
        }
        throw new IOException("MineSkin job " + jobId + " did not finish in time");
    }

    static String[] texture(String json) {
        String value = string(json, "\"value\"\\s*:\\s*\"([^\"]+)\"");
        String signature = string(json, "\"signature\"\\s*:\\s*\"([^\"]+)\"");
        return value != null && signature != null ? new String[] {value, signature} : null;
    }

    static void field(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8));
    }

    static String string(String text, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.DOTALL).matcher(text);
        return m.find() ? m.group(1) : null;
    }

    static long number(String text, String regex, long fallback) {
        String s = string(text, regex);
        return s == null ? fallback : Long.parseLong(s);
    }

    static String abbreviate(String s) {
        return s.length() > 400 ? s.substring(0, 400) + "..." : s;
    }

    // ---------------------------------------------------------------- yaml

    /** Reads the simple "mob: {value, signature}" YAML this tool writes. */
    static Map<String, String[]> readYml(Path file) throws IOException {
        Map<String, String[]> map = new TreeMap<>();
        if (!Files.exists(file)) return map;
        String current = null;
        String value = null;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.trim().startsWith("#")) continue;
            if (!line.startsWith(" ") && line.endsWith(":")) {
                current = line.substring(0, line.length() - 1).trim();
                value = null;
            } else if (current != null && line.trim().startsWith("value:")) {
                value = unquote(line.trim().substring(6));
            } else if (current != null && line.trim().startsWith("signature:") && value != null) {
                map.put(current, new String[] {value, unquote(line.trim().substring(10))});
            }
        }
        return map;
    }

    static String unquote(String s) {
        s = s.trim();
        return s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
    }

    static void writeYml(Path file, Map<String, String[]> map) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append("# Mojang-signed player skins applied while morphed (mob -> textures property).\n");
        out.append("# Generated by plugin_template/morph/tools/MobSkinTool.java; signatures do not expire.\n");
        for (Map.Entry<String, String[]> entry : map.entrySet()) {
            out.append(entry.getKey()).append(":\n");
            out.append("  value: \"").append(entry.getValue()[0]).append("\"\n");
            out.append("  signature: \"").append(entry.getValue()[1]).append("\"\n");
        }
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- main

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || !(args[0].equals("render") || args[0].equals("sign"))) {
            System.out.println("Usage:\n  java MobSkinTool.java render [--client-jar PATH] [--out DIR] [--only a,b]\n"
                    + "  java MobSkinTool.java sign --key KEY [--in DIR] [--yml FILE] [--only a,b] [--force]");
            System.exit(1);
        }
        Map<String, String> opts = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i++) {
            if (!args[i].startsWith("--")) continue;
            boolean flag = i + 1 >= args.length || args[i + 1].startsWith("--");
            opts.put(args[i].substring(2), flag ? "true" : args[++i]);
        }
        Set<String> only = opts.containsKey("only")
                ? Set.of(opts.get("only").toLowerCase(Locale.ROOT).split(","))
                : null;
        if (args[0].equals("render")) renderAll(opts, only);
        else signAll(opts, only);
    }

    static void renderAll(Map<String, String> opts, Set<String> only) throws IOException {
        Path jarPath = opts.containsKey("client-jar") ? Path.of(opts.get("client-jar")) : findClientJar();
        if (jarPath == null || !Files.exists(jarPath)) {
            System.err.println("Minecraft 1.20.1 client jar not found; pass --client-jar <path to 1.20.1.jar>.");
            System.exit(2);
        }
        Path out = Path.of(opts.getOrDefault("out", DEFAULT_OUT));
        Files.createDirectories(out);
        Map<String, BufferedImage> rendered = new TreeMap<>();
        try (ZipFile jar = new ZipFile(jarPath.toFile())) {
            for (Map.Entry<String, Spec> entry : specs().entrySet()) {
                String mob = entry.getKey();
                if (only != null && !only.contains(mob)) continue;
                if (jar.getEntry(entry.getValue().texture) == null) {
                    System.out.println("skip " + mob + ": texture not in jar (" + entry.getValue().texture + ")");
                    continue;
                }
                BufferedImage skin = render(jar, entry.getValue());
                ImageIO.write(skin, "png", out.resolve(mob + ".png").toFile());
                rendered.put(mob, skin);
            }
        }
        writeSheet(rendered, out.resolve("_preview.png"));
        System.out.println("Rendered " + rendered.size() + " skins to " + out.toAbsolutePath()
                + " (contact sheet: _preview.png).");
        System.out.println("Edit any PNG by hand if you like, then run: java " + "plugin_template/morph/tools/MobSkinTool.java sign --key <MineSkin key>");
    }

    static void signAll(Map<String, String> opts, Set<String> only) throws Exception {
        String key = opts.getOrDefault("key", System.getenv("MINESKIN_API_KEY"));
        if (key == null || key.isBlank() || key.equals("true")) {
            System.err.println("A MineSkin API key is required: --key <key> or MINESKIN_API_KEY (https://account.mineskin.org/keys).");
            System.exit(2);
        }
        Path in = Path.of(opts.getOrDefault("in", DEFAULT_OUT));
        Path yml = Path.of(opts.getOrDefault("yml", DEFAULT_YML));
        boolean force = opts.containsKey("force");
        Map<String, String[]> signed = readYml(yml);
        List<Path> pngs = new ArrayList<>();
        try (var stream = Files.list(in)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".png") && !p.getFileName().toString().startsWith("_"))
                    .sorted().forEach(pngs::add);
        }
        int done = 0, failed = 0;
        for (Path png : pngs) {
            String mob = png.getFileName().toString().replace(".png", "");
            if (only != null && !only.contains(mob)) continue;
            if (!force && signed.containsKey(mob)) continue;
            System.out.println("signing " + mob + " ...");
            try {
                signed.put(mob, sign(png, "mobmorph_" + mob, key));
                writeYml(yml, signed); // save after each skin so an interrupted run keeps its progress
                done++;
            } catch (IOException exception) {
                System.out.println("  failed: " + exception.getMessage());
                failed++;
            }
        }
        System.out.println("Signed " + done + " skins (" + failed + " failed); " + signed.size() + " total in " + yml.toAbsolutePath());
        System.out.println("Rebuild the plugin, or copy the file to mc_server/plugins/MobMorph/skins.yml.");
    }

    static Path findClientJar() {
        String home = System.getProperty("user.home");
        String appdata = System.getenv("APPDATA");
        List<Path> candidates = new ArrayList<>();
        if (appdata != null) candidates.add(Path.of(appdata, ".minecraft", "versions", "1.20.1", "1.20.1.jar"));
        candidates.add(Path.of(home, ".minecraft", "versions", "1.20.1", "1.20.1.jar"));
        candidates.add(Path.of(home, "Library", "Application Support", "minecraft", "versions", "1.20.1", "1.20.1.jar"));
        for (Path candidate : candidates) if (Files.exists(candidate)) return candidate;
        return null;
    }
}
