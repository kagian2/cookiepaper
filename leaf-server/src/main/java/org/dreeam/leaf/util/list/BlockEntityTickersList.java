package org.dreeam.leaf.util.list;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk; // CookiePaper

import java.util.Arrays;
import java.util.Collection;

/**
 * A list for ServerLevel's blockEntityTickers
 * <p>
 * This list behaves identically to ReferenceArrayList, but it has an additional method, `removeMarkedEntities`, that allows a list of integers to be passed indicating what
 * indexes should be deleted from the list
 * <p>
 * This is faster than using removeAll, since we don't need to compare the identity of each block entity, and faster than looping thru each index manually and deleting with remove,
 * since we don't need to resize the array every single removal.
 */
public final class BlockEntityTickersList extends ReferenceArrayList<TickingBlockEntity> {

    private final IntArrayList toRemove = new IntArrayList();

    private int minRemovalIndex = Integer.MAX_VALUE;
    private int lastAddedRemoveIndex = -1;
    private boolean isSorted = true;

    // CookiePaper start - skip sleeping block entities without touching them
    // One bit per list index, set when the entry has to be visited. The order of the visited entries is unchanged, and an
    // entry that wakes up at a later index is still visited in the same tick, exactly like when walking the whole list.
    private long[] awake = new long[16];
    private int indexed = 0; // entries [0, indexed) have their bit and index set

    public void indexNewEntries() {
        if (this.indexed > this.size) this.indexed = 0; // shrunk by something other than removeMarkedEntries
        this.reindexFrom(this.indexed);
    }

    private void reindexFrom(final int from) {
        final int size = this.size;
        final int words = (size + 63) >>> 6;
        if (words > this.awake.length) {
            this.awake = Arrays.copyOf(this.awake, Math.max(words, this.awake.length * 2));
        }
        final Object[] entries = this.a;
        for (int i = from; i < size; i++) {
            if (entries[i] instanceof LevelChunk.RebindableTickingBlockEntityWrapper wrapper) {
                wrapper.tickersList = this;
                wrapper.tickersListIndex = i;
                this.setAwake(i, !wrapper.isAsleep());
            } else {
                this.setAwake(i, true);
            }
        }
        this.indexed = size;
    }

    private void setAwake(final int index, final boolean value) {
        if (value) {
            this.awake[index >>> 6] |= 1L << index;
        } else {
            this.awake[index >>> 6] &= ~(1L << index);
        }
    }

    public void updateAwake(final LevelChunk.RebindableTickingBlockEntityWrapper wrapper) {
        final int index = wrapper.tickersListIndex;
        final Object[] entries = this.a;
        if (index >= 0 && index < this.indexed && index < this.size && entries[index] == wrapper) {
            this.setAwake(index, !wrapper.isAsleep());
        }
    }

    /**
     * @return the first index at or after from that has to be visited, or -1
     */
    public int nextAwake(final int from) {
        final int size = this.indexed;
        if (from >= size) return -1;
        final long[] awake = this.awake;
        final int lastWord = (size - 1) >>> 6;
        int word = from >>> 6;
        long bits = awake[word] & (-1L << from);
        while (bits == 0L) {
            if (++word > lastWord) return -1;
            bits = awake[word];
        }
        final int index = (word << 6) + Long.numberOfTrailingZeros(bits);
        return index < size ? index : -1;
    }

    @Override
    public TickingBlockEntity set(final int index, final TickingBlockEntity ticker) {
        this.indexed = Math.min(this.indexed, index);
        return super.set(index, ticker);
    }

    @Override
    public void add(final int index, final TickingBlockEntity ticker) {
        this.indexed = Math.min(this.indexed, index);
        super.add(index, ticker);
    }

    @Override
    public TickingBlockEntity remove(final int index) {
        this.indexed = Math.min(this.indexed, index);
        return super.remove(index);
    }

    @Override
    public void removeElements(final int from, final int to) {
        this.indexed = Math.min(this.indexed, from);
        super.removeElements(from, to);
    }

    @Override
    public boolean removeAll(final Collection<?> c) {
        this.indexed = 0;
        return super.removeAll(c);
    }

    @Override
    public boolean removeIf(final java.util.function.Predicate<? super TickingBlockEntity> filter) {
        this.indexed = 0;
        return super.removeIf(filter);
    }
    // CookiePaper end - skip sleeping block entities without touching them

    public BlockEntityTickersList() {
        super();
    }

    /**
     * Creates a new array list and fills it with a given collection.
     *
     * @param c a collection that will be used to fill the array list.
     */
    public BlockEntityTickersList(final Collection<? extends TickingBlockEntity> c) {
        super(c);
    }

    /**
     * Marks an entry as removed
     *
     * @param index the index of the item on the list to be marked as removed
     */
    public void markAsRemoved(final int index) {
        if (index < this.minRemovalIndex) {
            this.minRemovalIndex = index;
        }

        if (index < this.lastAddedRemoveIndex) {
            this.isSorted = false; // in theory, this should never happen as the TE iteration order is incremental
        }

        this.lastAddedRemoveIndex = index;
        this.toRemove.add(index);
    }

    /**
     * Removes elements that have been marked as removed.
     */
    public void removeMarkedEntries() {
        if (this.toRemove.isEmpty()) {
            return;
        }

        if (!this.isSorted) {
            IntArrays.quickSort(this.toRemove.elements(), 0, this.toRemove.size());
            minRemovalIndex = this.toRemove.getInt(0);
        }

        removeBySortedIndices();

        this.toRemove.clear();
        this.minRemovalIndex = Integer.MAX_VALUE;
        this.lastAddedRemoveIndex = -1;
        this.isSorted = true;
    }

    private void removeBySortedIndices() {
        if (this.minRemovalIndex >= this.size) {
            return;
        }

        final int[] removeIndices = this.toRemove.elements();
        final int removeCount = this.toRemove.size();
        final Object[] backingArray = this.a;

        int writeIndex = this.minRemovalIndex;
        int prevRemoveIndex = this.minRemovalIndex;

        for (int i = 1; i < removeCount; i++) {
            int currRemoveIndex = removeIndices[i];

            if (currRemoveIndex == prevRemoveIndex) {
                continue;
            }

            int length = currRemoveIndex - (prevRemoveIndex + 1);

            if (length > 0) {
                System.arraycopy(backingArray, prevRemoveIndex + 1, backingArray, writeIndex, length);
                writeIndex += length;
            }
            prevRemoveIndex = currRemoveIndex;
        }

        int tailLength = this.size - (prevRemoveIndex + 1);
        if (tailLength > 0) {
            System.arraycopy(backingArray, prevRemoveIndex + 1, backingArray, writeIndex, tailLength);
            writeIndex += tailLength;
        }

        Arrays.fill(backingArray, writeIndex, this.size, null);
        this.size = writeIndex;
        this.reindexFrom(this.minRemovalIndex); // CookiePaper - skip sleeping block entities without touching them
    }

    @Override
    public void clear() {
        super.clear();
        this.indexed = 0; // CookiePaper - skip sleeping block entities without touching them
        this.toRemove.clear();
        this.minRemovalIndex = Integer.MAX_VALUE;
        this.lastAddedRemoveIndex = -1;
        this.isSorted = true;
    }
}
