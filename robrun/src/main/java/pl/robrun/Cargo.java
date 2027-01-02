package pl.robrun;

import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Ładunek nosi się na plecach: nie da się skakać, a wyciągnięcie broni go upuszcza. */
final class Cargo {
    private final RobRunPlugin plugin;

    Cargo(RobRunPlugin plugin) { this.plugin = plugin; }

    boolean carry(Player p, ItemStack it) {
        Profile pr = plugin.profile(p);
        if (pr.cargo != null) return false;
        pr.cargo = it.asOne();
        pr.cargoEntity = p.getWorld().spawn(p.getLocation(), ItemDisplay.class, d -> {
            d.setItemStack(pr.cargo);
            d.setTransformation(new Transformation(new Vector3f(0, -0.55f, -0.55f), new Quaternionf(), new Vector3f(0.75f), new Quaternionf()));
            d.setTeleportDuration(1);
            Npcs.temp(d);
        });
        p.addPassenger(pr.cargoEntity);
        var jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.setBaseValue(0);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, PotionEffect.INFINITE_DURATION, 0, false, false));
        p.playSound(p, Sound.BLOCK_WOOD_PLACE, 1, 0.7f);
        Msg.send(p, "Niesiesz: " + Items.def(Items.id(it)).name() + ". <white>PPM w auto</white> — do bagażnika, <white>Shift + PPM</white> — odłóż.");
        return true;
    }

    ItemStack take(Player p) {
        Profile pr = plugin.profile(p);
        ItemStack it = pr.cargo;
        if (it == null) return null;
        pr.cargo = null;
        if (pr.cargoEntity != null) pr.cargoEntity.remove();
        pr.cargoEntity = null;
        var jump = p.getAttribute(Attribute.JUMP_STRENGTH);
        if (jump != null) jump.setBaseValue(0.42);
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        return it;
    }

    void drop(Player p) {
        ItemStack it = take(p);
        if (it == null) return;
        Location l = p.getLocation();
        Item drop = l.getWorld().dropItem(l, it);
        drop.setPickupDelay(30);
        drop.customName(Msg.mm("<green>" + Items.def(Items.id(it)).name()));
        drop.setCustomNameVisible(true);
    }

    void face(Player p) {
        Profile pr = plugin.profile(p);
        if (pr.cargoEntity != null && pr.cargoEntity.isValid()) pr.cargoEntity.setRotation(p.getBodyYaw(), 0);
    }
}
