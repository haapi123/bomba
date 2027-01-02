package pl.robrun;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;

/** Wszystkie punkty mapy, zapisane w points.yml — administrator może dodawać własne komendą. */
final class Points {
    private final File file;
    private final List<Point> all = new ArrayList<>();
    private final Map<Long, Point> byBlock = new HashMap<>();

    Points(File file) {
        this.file = file;
        for (String s : YamlConfiguration.loadConfiguration(file).getStringList("points")) add(Point.read(s));
    }

    private static long key(int x, int y, int z) { return (long) (x + 4096) << 32 | (long) (z + 4096) << 12 | (y + 64); }

    void add(Point p) {
        all.add(p);
        byBlock.put(key(p.x(), p.y(), p.z()), p);
    }

    boolean remove(Point p) { return all.remove(p) & byBlock.remove(key(p.x(), p.y(), p.z()), p); }

    void clear() { all.clear(); byBlock.clear(); }

    List<Point> all() { return all; }

    List<Point> of(Point.Type t) { return all.stream().filter(p -> p.type() == t).toList(); }

    List<Point> target(String id) { return all.stream().filter(p -> p.type().heist && p.data().equals(id)).toList(); }

    /** Drzwi i gabloty mają dwa (skarbiec trzy) bloki wysokości, więc szukamy też niżej. */
    Point at(Block b) {
        for (int dy = 0; dy <= 2; dy++) {
            Point p = byBlock.get(key(b.getX(), b.getY() - dy, b.getZ()));
            if (p != null && (dy == 0 || p.type().door() || p.type() == Point.Type.SUSPICIOUS
                    || dy == 1 && (p.type() == Point.Type.JEWEL || p.type() == Point.Type.EXHIBIT))) return p;
        }
        return null;
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("points", all.stream().map(Point::write).toList());
        try { y.save(file); } catch (IOException e) { RobRunPlugin.get().getLogger().severe("points.yml: " + e); }
    }
}
