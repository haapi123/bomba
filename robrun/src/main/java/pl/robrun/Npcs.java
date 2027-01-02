package pl.robrun;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Postacie (manekiny) i napisy. Nie zapisują się w świecie — stawiamy je od nowa przy każdym starcie. */
final class Npcs {
    private final RobRunPlugin plugin;
    final Map<UUID, Point> byEntity = new HashMap<>();
    final Map<Point, Mannequin> byPoint = new HashMap<>();
    private final Set<Entity> spawned = new HashSet<>();

    Npcs(RobRunPlugin plugin) { this.plugin = plugin; }

    boolean isNpc(Entity e) { return byEntity.containsKey(e.getUniqueId()); }

    void spawnAll() {
        World w = plugin.world();
        for (Entity e : List.copyOf(w.getEntities())) if (e.getScoreboardTags().contains("robrun")) e.remove();
        for (Point p : plugin.points.all()) {
            if (p.type().npc()) npc(p);
            switch (p.type()) {
                case SIGN -> sign(p);
                case ATM -> label(p.center(w).add(0, 1.3, 0), "<aqua><b>BANKOMAT", 0.8f);
                case PARKING -> label(p.center(w).add(0.5, 1.9, 0), "<blue><b>P</b> <white>Parking", 0.9f);
                case SUSPICIOUS -> label(p.center(w).add(0, 2, 0.6), "<dark_purple>Podejrzane drzwi", 0.7f);
                case SETTLEMENT -> label(p.center(w).add(0, 2.1, 0), "<gold><b>" + Layout.SETTLEMENTS[Integer.parseInt(p.data())]
                        + "</b> <gray>(poziom " + (Integer.parseInt(p.data()) + 1) + ")", 1.3f);
                default -> {}
            }
        }
        label(new Location(w, Layout.MOTEL_X + 23, Layout.Y + 3.1, Layout.MOTEL_Z + 11), "<green><b>RULETKA", 0.9f);
        for (int b : Layout.BRIDGES) {
            TextDisplay out = text(new Location(w, b + 4, Layout.Y + 5, Layout.BORDER_Z), "<red>▲ LOOTY BAY ▲\n<gray>tu działa prawo", 2.2f);
            out.setBillboard(Display.Billboard.VERTICAL);
        }
    }

    private void sign(Point p) {
        var t = Targets.get(p.data());
        String color = t == null ? "<yellow>" : switch (t.size()) {
            case SMALL -> "<white>"; case MEDIUM -> "<aqua>"; case LARGE -> "<gold>"; case HOUSE -> "<green>";
        };
        TextDisplay d = text(new Location(plugin.world(), p.x() + 1, p.y() - 0.1, p.z() + 0.15, 0, 0), color + "<b>" + (t == null ? p.data() : t.name()),
                t != null && t.size() == Targets.Size.LARGE ? 3.6f : 2.6f);
        d.setBillboard(Display.Billboard.FIXED);
    }

    void label(Location l, String mm, float scale) { text(l, mm, scale); }

    TextDisplay text(Location l, String mm, float scale) {
        TextDisplay d = l.getWorld().spawn(l, TextDisplay.class, t -> {
            t.text(Msg.mm(mm));
            t.setBillboard(Display.Billboard.VERTICAL);
            t.setBackgroundColor(Color.fromARGB(0x60000000));
            t.setBrightness(new Display.Brightness(15, 15));
            t.setViewRange(0.9f);
            t.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), new Quaternionf()));
            temp(t);
        });
        spawned.add(d);
        return d;
    }

    static void temp(Entity e) {
        e.setPersistent(false);
        e.addScoreboardTag("robrun");
    }

    Mannequin npc(Point p) {
        Mannequin old = byPoint.remove(p);
        if (old != null) { byEntity.remove(old.getUniqueId()); old.remove(); }
        record Look(String name, int shirt, int pants, Material hand) {}
        Look look = switch (p.type()) {
            case LENNY -> new Look("<gold><b>Lenny", 0xb5452c, 0x3a2f28, null);
            case FENCE -> new Look("<green><b>$ PASER $", 0x2b2b33, 0x1c1c22, Material.EMERALD);
            case SMUGGLER -> new Look("<dark_aqua><b>PRZEMYTNIK", 0x5b5138, 0x2e2a20, Material.BARREL);
            case BANKER -> new Look("<aqua><b>Kasjer bankowy", 0x1f3a5f, 0x14233a, null);
            case POLICE_DESK -> new Look("<blue><b>Rejestracja policji", 0x1b3fa0, 0x11245c, null);
            default -> new Look(null, 0x8a9aa8, 0x3b3f4a, null);
        };
        Location l = p.feet(plugin.world());
        Mannequin m = l.getWorld().spawn(l, Mannequin.class, e -> {
            // UUID wybiera jedną z domyślnych skórek Minecrafta, więc każdy NPC wygląda trochę inaczej.
            e.setProfile(ResolvableProfile.resolvableProfile().uuid(new UUID(p.x() * 31L + p.z(), p.z() * 17L ^ p.x())).build());
            e.setDescription(null);
            e.setImmovable(true);
            e.setRemoveWhenFarAway(false);
            e.setSilent(true);
            var max = e.getAttribute(Attribute.MAX_HEALTH);
            if (max != null) max.setBaseValue(20);
            var eq = e.getEquipment();
            eq.setItem(EquipmentSlot.CHEST, dyed(Material.LEATHER_CHESTPLATE, look.shirt));
            eq.setItem(EquipmentSlot.LEGS, dyed(Material.LEATHER_LEGGINGS, look.pants));
            if (look.hand != null) eq.setItemInMainHand(new ItemStack(look.hand));
            temp(e);
        });
        byEntity.put(m.getUniqueId(), p);
        byPoint.put(p, m);
        spawned.add(m);
        if (look.name != null) label(l.clone().add(0, 2.25, 0), look.name, 1f);
        return m;
    }

    void hide(Point p) {
        Mannequin m = byPoint.remove(p);
        if (m != null) { byEntity.remove(m.getUniqueId()); m.remove(); }
    }

    static ItemStack dyed(Material m, int rgb) {
        ItemStack it = new ItemStack(m);
        it.editMeta(LeatherArmorMeta.class, a -> a.setColor(Color.fromRGB(rgb)));
        return it;
    }

    void removeAll() {
        spawned.forEach(Entity::remove);
        spawned.clear(); byEntity.clear(); byPoint.clear();
    }
}
