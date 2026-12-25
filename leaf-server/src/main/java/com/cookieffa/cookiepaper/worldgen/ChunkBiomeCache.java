package com.cookieffa.cookiepaper.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;

/**
 * Remembers the noise biomes in and directly around one chunk while that chunk is generated.
 * Surface rules ask for the biome of every block, but there is only one biome per 4x4x4 blocks.
 * Used by a single thread for a single chunk, so nothing here is shared or kept.
 */
public final class ChunkBiomeCache implements BiomeResolver {

    // A chunk is 4 quarts wide. The biome zoom looks at most one quart further on each side.
    private static final int WIDTH = 6;

    private final BiomeResolver source;
    private final int minQuartX;
    private final int minQuartY;
    private final int minQuartZ;
    private final int height;
    private final Holder<Biome>[] biomes;

    @SuppressWarnings("unchecked")
    public ChunkBiomeCache(final BiomeResolver source, final int minBlockX, final int minBlockY, final int minBlockZ, final int blockHeight) {
        this.source = source;
        this.minQuartX = (minBlockX >> 2) - 1;
        this.minQuartY = (minBlockY >> 2) - 1;
        this.minQuartZ = (minBlockZ >> 2) - 1;
        this.height = (blockHeight >> 2) + 3;
        this.biomes = new Holder[WIDTH * WIDTH * this.height];
    }

    @Override
    public Holder<Biome> getNoiseBiome(final int quartX, final int quartY, final int quartZ) {
        final int x = quartX - this.minQuartX;
        final int y = quartY - this.minQuartY;
        final int z = quartZ - this.minQuartZ;
        if ((x | y | z) < 0 || x >= WIDTH || y >= this.height || z >= WIDTH) {
            return this.source.getNoiseBiome(quartX, quartY, quartZ);
        }
        final int index = (x * WIDTH + z) * this.height + y;
        Holder<Biome> biome = this.biomes[index];
        if (biome == null) {
            biome = this.source.getNoiseBiome(quartX, quartY, quartZ);
            this.biomes[index] = biome;
        }
        return biome;
    }
}
