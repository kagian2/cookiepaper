package com.cookieffa.cookiepaper;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.stream.LongStream;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import org.slf4j.Logger;

/**
 * Writes the block and biome sections of a saved chunk without running the generic codecs for every palette entry. The codecs
 * allocated most of the memory used while chunks unload, enough to force a full garbage collection when many players left at once.
 * <p>
 * The result equals what the codecs produce. The tag of a block state is made once, by the original codec, and then shared between
 * chunks: nothing changes the tags of a chunk between encoding and writing. Start with -Dcookiepaper.verifyChunkSaves=true to
 * compare every section with the codec result.
 */
public final class ChunkSaveEncoder {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean VERIFY = Boolean.getBoolean("cookiepaper.verifyChunkSaves");
    private static final AtomicLong CHECKED = new AtomicLong();
    private static final AtomicLong DIFFERENT = new AtomicLong();
    private static final AtomicReferenceArray<Tag> STATE_TAGS = new AtomicReferenceArray<>(Block.BLOCK_STATE_REGISTRY.size());

    private ChunkSaveEncoder() {
    }

    public static Tag blockStates(final PalettedContainerFactory factory, final PalettedContainer<BlockState> states) {
        final PalettedContainerRO.PackedData<BlockState> packed = states.pack(factory.blockStatesStrategy());
        final List<BlockState> entries = packed.paletteEntries();
        final ListTag palette = new ListTag();
        for (int i = 0, size = entries.size(); i < size; i++) {
            palette.add(tagOf(entries.get(i)));
        }
        return finish(palette, packed, factory.blockStatesContainerCodec(), states);
    }

    public static Tag biomes(final PalettedContainerFactory factory, final PalettedContainerRO<Holder<Biome>> biomes) {
        final PalettedContainerRO.PackedData<Holder<Biome>> packed = biomes.pack(factory.biomeStrategy());
        final List<Holder<Biome>> entries = packed.paletteEntries();
        final ListTag palette = new ListTag();
        for (int i = 0, size = entries.size(); i < size; i++) {
            if (!(entries.get(i) instanceof Holder.Reference<Biome> reference)) {
                return encode(factory.biomeContainerCodec(), biomes); // let the codec report it
            }
            palette.add(StringTag.valueOf(reference.key().identifier().toString()));
        }
        return finish(palette, packed, factory.biomeContainerCodec(), biomes);
    }

    private static Tag tagOf(final BlockState state) {
        final int id = Block.BLOCK_STATE_REGISTRY.getId(state);
        if (id < 0 || id >= STATE_TAGS.length()) {
            return encode(BlockState.CODEC, state);
        }
        Tag tag = STATE_TAGS.get(id);
        if (tag == null) {
            tag = encode(BlockState.CODEC, state);
            STATE_TAGS.set(id, tag);
        }
        return tag;
    }

    private static <C> Tag finish(final ListTag palette, final PalettedContainerRO.PackedData<?> packed, final Codec<C> codec, final C container) {
        final CompoundTag result = new CompoundTag();
        result.put("palette", palette);
        final LongStream data = packed.storage().orElse(null);
        if (data != null) {
            result.put("data", new LongArrayTag(data.toArray()));
        }
        if (VERIFY) {
            verify(result, encode(codec, container));
        }
        return result;
    }

    private static <C> Tag encode(final Codec<C> codec, final C value) {
        return codec.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
    }

    private static void verify(final Tag result, final Tag expected) {
        final long checked = CHECKED.incrementAndGet();
        if (!result.equals(expected)) {
            DIFFERENT.incrementAndGet();
            LOGGER.error("Saved section differs from the codec result: {} instead of {}", result, expected);
        }
        if (checked == 1L || checked % 5000L == 0L) {
            LOGGER.info("Chunk save check: {} sections compared, {} different", checked, DIFFERENT.get());
        }
    }
}
