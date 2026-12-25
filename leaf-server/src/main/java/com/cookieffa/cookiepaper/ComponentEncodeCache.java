package com.cookieffa.cookiepaper;

import java.util.Locale;
import java.util.Objects;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.codec.StreamCodec;

/**
 * Remembers the encoded bytes of recently sent plain text components. Tab lists, scoreboards, boss bars and name tags send the
 * same text to every player, and turning it into NBT again for each of them was a third of the work of the network threads.
 * <p>
 * Only trees of plain text without hover events are kept, so the bytes do not depend on translations or registries that can be
 * reloaded. The hash is stored when an entry is made: a component that is changed after it was sent no longer matches it.
 * The table has a fixed size and entries are immutable, so racing threads at worst encode a component twice.
 */
public final class ComponentEncodeCache {
    private static final int SIZE = 512;
    private static final int MAX_BYTES = 2048;
    private static final int MAX_PARTS = 64;
    private static final Entry[] ENTRIES = new Entry[SIZE];

    private record Entry(int hash, Component component, Locale locale, RegistryAccess registries, byte[] bytes) {
    }

    private ComponentEncodeCache() {
    }

    public static StreamCodec<RegistryFriendlyByteBuf, Component> wrap(final StreamCodec<RegistryFriendlyByteBuf, Component> codec) {
        return new StreamCodec<>() {
            @Override
            public Component decode(final RegistryFriendlyByteBuf input) {
                return codec.decode(input);
            }

            @Override
            public void encode(final RegistryFriendlyByteBuf output, final Component value) {
                if (!(value instanceof MutableComponent)) {
                    codec.encode(output, value);
                    return;
                }
                final int hash = value.hashCode();
                final int slot = (hash ^ (hash >>> 16)) & (SIZE - 1);
                final Entry entry = ENTRIES[slot];
                if (entry != null && entry.hash == hash && entry.registries == output.registryAccess()
                    && Objects.equals(entry.locale, output.adventure$locale) && entry.component.equals(value)) {
                    output.writeBytes(entry.bytes);
                    return;
                }
                final int start = output.writerIndex();
                codec.encode(output, value);
                final int length = output.writerIndex() - start;
                if (length > 0 && length <= MAX_BYTES && countPlain(value, 0) <= MAX_PARTS) {
                    final byte[] bytes = new byte[length];
                    output.getBytes(start, bytes);
                    // the copy keeps the entry independent of later changes to the sent component
                    ENTRIES[slot] = new Entry(hash, copy(value), output.adventure$locale, output.registryAccess(), bytes);
                }
            }
        };
    }

    /** Number of parts, or a value above the limit when some part is not plain text. */
    private static int countPlain(final Component component, int count) {
        if (++count > MAX_PARTS || !(component instanceof MutableComponent) || !(component.getContents() instanceof PlainTextContents)
            || component.getStyle().getHoverEvent() != null || component.getStyle().getClickEvent() != null) {
            return MAX_PARTS + 1;
        }
        for (final Component sibling : component.getSiblings()) {
            count = countPlain(sibling, count);
            if (count > MAX_PARTS) {
                return count;
            }
        }
        return count;
    }

    private static Component copy(final Component component) {
        final MutableComponent copy = component.plainCopy().setStyle(component.getStyle());
        for (final Component sibling : component.getSiblings()) {
            copy.append(copy(sibling));
        }
        return copy;
    }
}
