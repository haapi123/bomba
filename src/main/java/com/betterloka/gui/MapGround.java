package com.betterloka.gui;

import com.betterloka.BetterLokaClient;
import com.betterloka.map.Continent;
import com.betterloka.map.MapTerrain;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;

/**
 * Loka's own ground, drawn into a box: for the map's screen and for the minimap alike.
 *
 * <p>Two layers. The coarse one covers the whole continent in a few dozen tiles, so the island is
 * there complete the moment it is looked at. The sharp one is drawn over it and only for the box
 * itself. Where a sharp tile has not arrived the coarse one is left showing, which is why closing in
 * never flashes holes.
 *
 * @param blocks world blocks to one pixel of the interface
 */
record MapGround(Continent continent, double centerX, double centerZ, double blocks, int x, int y, int width, int height) {

    private double worldLeft() {
        return centerX - width * blocks / 2;
    }

    private double worldRight() {
        return centerX + width * blocks / 2;
    }

    private double worldTop() {
        return centerZ - height * blocks / 2;
    }

    private double worldBottom() {
        return centerZ + height * blocks / 2;
    }

    void draw(GuiGraphicsExtractor context) {
        MapTerrain terrain = BetterLokaClient.mapTerrain();
        terrain.beginFrame();
        layer(context, terrain, MapTerrain.BASE_LEVEL);
        int detail = detail();
        if (detail < MapTerrain.BASE_LEVEL) {
            layer(context, terrain, detail);
            prefetchRing(terrain, detail);
        }
    }

    /** The level the sharp layer is drawn at. */
    int detail() {
        // Blocks per real pixel, not per interface pixel: see MapTerrain.levelFor.
        int detail = LokaMapScreen.devLegacyTerrain ? MapTerrain.devLegacyLevelFor(blocks)
                : MapTerrain.levelFor(MapTerrain.perRealPixel(blocks));
        // Step out until the layer fits the texture budget. See MapTerrain.MAX_DETAIL_TILES.
        while (detail < MapTerrain.BASE_LEVEL && tilesAcross(detail) > MapTerrain.MAX_DETAIL_TILES) {
            detail++;
        }
        return detail;
    }

    /** How many tiles of one level the box covers. */
    private int tilesAcross(int level) {
        int step = 1 << level;
        long columns = (MapTerrain.tileXAt(worldRight(), level) - MapTerrain.tileXAt(worldLeft(), level)) / step + 1;
        long rows = (MapTerrain.tileYAt(worldTop(), level) - MapTerrain.tileYAt(worldBottom(), level)) / step + 1;
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, columns) * Math.max(0, rows));
    }

    /**
     * Asks for the ring of tiles just outside the box.
     *
     * <p>A tile is only ever asked for when it is about to be drawn, which means the first frame it
     * is wanted is the first frame anyone has heard of it — so a pan walks a moving edge of ground
     * that has not arrived. One ring of margin covers the distance a drag crosses while a tile is in
     * the air, and costs nothing once fetched: tiles are kept on disk.
     */
    private void prefetchRing(MapTerrain terrain, int level) {
        int step = 1 << level;
        int firstX = MapTerrain.tileXAt(worldLeft(), level) - step;
        int lastX = MapTerrain.tileXAt(worldRight(), level) + step;
        int firstY = MapTerrain.tileYAt(worldBottom(), level) - step;
        int lastY = MapTerrain.tileYAt(worldTop(), level) + step;
        for (int tileX = firstX; tileX <= lastX; tileX += step) {
            for (int tileY = firstY; tileY <= lastY; tileY += step) {
                if (tileX == firstX || tileX == lastX || tileY == firstY || tileY == lastY) {
                    terrain.tile(continent, level, tileX, tileY);
                }
            }
        }
    }

    /**
     * One zoom's worth of ground, drawn as a single transformed sheet.
     *
     * <p>The tiles are laid out on their own whole-texel grid and the grid is then placed and scaled
     * to the view, rather than each tile being rounded onto screen pixels by itself. Two things fall
     * out of that. Neighbours share an edge exactly whatever the zoom happens to be, so the grid of
     * hairline seams the old placement drew through the ground cannot occur. And the sheet is placed
     * at a fractional position, so panning slides it rather than stepping it a whole pixel at a time
     * — which at the interface scales people actually play at was a jump of three or four real
     * pixels, and is most of what "not smooth" was.
     */
    private void layer(GuiGraphicsExtractor context, MapTerrain terrain, int level) {
        int step = 1 << level;
        int firstX = MapTerrain.tileXAt(worldLeft(), level);
        int lastX = MapTerrain.tileXAt(worldRight(), level);
        int firstY = MapTerrain.tileYAt(worldBottom(), level);
        int lastY = MapTerrain.tileYAt(worldTop(), level);

        // Tile indices count west to east but south to north, so the grid's own corner is the
        // westernmost column and the northernmost row: firstX and lastY.
        double cornerX = x + (MapTerrain.tileWorldX(firstX) - worldLeft()) / blocks;
        double cornerY = y + (MapTerrain.tileWorldZ(lastY) - worldTop()) / blocks;
        float scale = (float) (MapTerrain.blocksPerTile(level) / blocks / MapTerrain.TILE_PIXELS);
        if (scale <= 0 || !Float.isFinite(scale)) {
            return;
        }

        var matrices = context.pose();
        matrices.pushMatrix();
        matrices.translate((float) cornerX, (float) cornerY);
        matrices.scale(scale, scale);
        for (int tileX = firstX; tileX <= lastX; tileX += step) {
            int gridX = (tileX - firstX) / step * MapTerrain.TILE_PIXELS;
            for (int tileY = firstY; tileY <= lastY; tileY += step) {
                var id = terrain.tile(continent, level, tileX, tileY);
                if (id == null) {
                    continue;
                }
                int gridY = (lastY - tileY) / step * MapTerrain.TILE_PIXELS;
                context.blit(RenderPipelines.GUI_TEXTURED, id, gridX, gridY, 0f, 0f,
                        MapTerrain.TILE_PIXELS, MapTerrain.TILE_PIXELS, MapTerrain.TILE_PIXELS, MapTerrain.TILE_PIXELS,
                        MapTerrain.TILE_PIXELS, MapTerrain.TILE_PIXELS, 0xFFFFFFFF);
            }
        }
        matrices.popMatrix();
    }
}
