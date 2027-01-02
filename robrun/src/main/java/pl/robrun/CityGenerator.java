package pl.robrun;

import java.util.List;
import java.util.Random;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;

/** Teren: ulice, chodniki, mosty, woda i pustynia. Budynki stawia później {@link CityBuilder}. */
final class CityGenerator extends ChunkGenerator {
    @Override
    public void generateNoise(WorldInfo info, Random random, int cx, int cz, ChunkData d) {
        for (int i = 0; i < 16; i++)
            for (int j = 0; j < 16; j++) {
                int x = cx * 16 + i, z = cz * 16 + j, y = Layout.Y;
                d.setBlock(i, 40, j, Material.BEDROCK);
                Layout.Surface s = Layout.surface(x, z);
                if (s == Layout.Surface.WATER || s == Layout.Surface.BRIDGE || s == Layout.Surface.RAIL || z > Layout.CITY_Z2 && s == Layout.Surface.LINE && z < Layout.DESERT_Z) {
                    d.setRegion(i, 41, j, i + 1, 54, j + 1, Material.SANDSTONE);
                    d.setRegion(i, 54, j, i + 1, 56, j + 1, Material.SAND);
                    d.setRegion(i, 56, j, i + 1, 63, j + 1, Material.WATER);
                    if (s != Layout.Surface.WATER) {
                        if (Math.floorMod(z, 10) < 2) d.setRegion(i, 56, j, i + 1, 63, j + 1, Material.STONE_BRICKS);
                        d.setBlock(i, 63, j, Material.STONE_BRICKS);
                        d.setBlock(i, y, j, s == Layout.Surface.LINE ? Material.WHITE_CONCRETE : s == Layout.Surface.RAIL
                                ? Material.POLISHED_ANDESITE : Material.GRAY_CONCRETE);
                        if (s == Layout.Surface.RAIL) d.setBlock(i, y + 1, j, Material.STONE_BRICK_WALL);
                    }
                    continue;
                }
                boolean desert = z >= Layout.DESERT_Z;
                int h = Layout.height(x, z);
                d.setRegion(i, 41, j, i + 1, 58, j + 1, Material.STONE);
                d.setRegion(i, 58, j, i + 1, h, j + 1, desert ? Material.SANDSTONE : Material.DIRT);
                int noise = Math.floorMod(x * 7349 ^ z * 9151, 97);
                d.setBlock(i, h, j, switch (s) {
                    case ROAD -> noise < 20 ? Material.CYAN_TERRACOTTA : Material.GRAY_CONCRETE;
                    case LINE -> Material.YELLOW_CONCRETE;
                    case KERB -> Material.POLISHED_ANDESITE;
                    case SIDEWALK -> noise < 15 ? Material.ANDESITE : Material.SMOOTH_STONE;
                    case GRASS -> Material.GRASS_BLOCK;
                    case PLAZA -> noise < 12 ? Material.POLISHED_DIORITE : Material.LIGHT_GRAY_CONCRETE;
                    case PATH -> noise < 30 ? Material.GRAVEL : noise < 60 ? Material.COARSE_DIRT : Material.PACKED_MUD;
                    case PAD -> noise < 25 ? Material.CUT_SANDSTONE : Material.SMOOTH_SANDSTONE;
                    default -> Material.SAND;
                });
                if (s == Layout.Surface.SAND && Math.abs(x) < 210 && z < 275 && z > Layout.DESERT_Z + 3) {
                    int r = Math.floorMod(x * 31337 + z * 7919 ^ x * z, 1009);
                    if (r == 1) d.setRegion(i, h + 1, j, i + 1, h + 2 + Math.floorMod(x, 3), j + 1, Material.CACTUS);
                    else if (r < 8) d.setBlock(i, h + 1, j, Material.DEAD_BUSH);
                }
            }
    }

    @Override
    public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
        return new BiomeProvider() {
            @Override public Biome getBiome(WorldInfo i, int x, int y, int z) {
                return z >= Layout.BORDER_Z ? Biome.DESERT : Biome.PLAINS;
            }

            @Override public List<Biome> getBiomes(WorldInfo i) { return List.of(Biome.DESERT, Biome.PLAINS); }
        };
    }

    @Override
    public Location getFixedSpawnLocation(World w, Random r) {
        return new Location(w, 0.5, Layout.Y + 1, Layout.MOTEL_Z + Layout.MOTEL_D - 4.5, 180, 0);
    }
}
