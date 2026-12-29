package com.example.akaishi.forbidden.ritual;

import com.example.akaishi.forbidden.ritual.data.RitualDefinition;
import com.example.akaishi.forbidden.ritual.data.RitualDefinitionParser;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.TreeSet;

/** Server-only Run format. A change in execution semantics or parser defaults needs a new version. */
final class RitualSnapshot {
    static final int VERSION = 3;
    static final int BILLING_VERSION = 1;
    private static final String CHECKSUM = "RunChecksum";

    private RitualSnapshot() {}

    static final class Invalid extends IllegalArgumentException {
        final String reason;

        Invalid(String reason) {
            super(reason);
            this.reason = reason;
        }
    }

    static void seal(CompoundTag receipt) {
        receipt.putByteArray(CHECKSUM, checksum(receipt));
    }

    static RitualDefinition read(CompoundTag tag) {
        if (tag.contains("CommitPending")) throw new Invalid("incomplete_commit");
        if (!tag.contains("RecipeVersion", Tag.TAG_INT) || tag.getInt("RecipeVersion") != VERSION
                || !tag.contains("BillingVersion", Tag.TAG_INT) || tag.getInt("BillingVersion") != BILLING_VERSION) {
            throw new Invalid("unsupported_version");
        }
        if (!tag.contains("Recipe", Tag.TAG_BYTE_ARRAY)) throw new Invalid("missing_definition");
        if (!tag.contains(CHECKSUM, Tag.TAG_BYTE_ARRAY)
                || !MessageDigest.isEqual(checksum(tag), tag.getByteArray(CHECKSUM))) {
            throw new Invalid("checksum_mismatch");
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("Id"));
        if (id == null) throw new Invalid("invalid_definition");
        byte[] source = tag.getByteArray("Recipe");
        // The compact parser input includes the file id. An exact round trip rejects missing ids,
        // malformed UTF-8 and lenient JSON repairs.
        RitualDefinition definition;
        try {
            var json = JsonParser.parseString(new String(source, StandardCharsets.UTF_8));
            definition = RitualDefinitionParser.parse(id, json, RitualDefinitionParser.BUILT_IN);
        } catch (RuntimeException malformed) {
            throw new Invalid("invalid_definition");
        }
        if (!Arrays.equals(source, definition.executionJson().getBytes(StandardCharsets.UTF_8))) {
            throw new Invalid("invalid_definition");
        }
        return definition;
    }

    /** Check all fields, including optional ones and exact NBT types, against the reconstructed ledger. */
    static void verifyReceipt(CompoundTag tag, CompoundTag reconstructed) {
        reconstructed.put(CHECKSUM, tag.get(CHECKSUM));
        if (!reconstructed.equals(tag)) throw new Invalid("invalid_ledger");
    }

    // NBT compound iteration order is not stable across chunk saves. Hash typed values with sorted
    // keys, preserving list order, arrays and floating-point precision. This detects corruption,
    // not deliberate changes by a world editor that can also recompute the checksum.
    private static byte[] checksum(CompoundTag tag) {
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), hash))) {
                write(tag, out, 0);
            }
            return hash.digest();
        } catch (NoSuchAlgorithmException | IOException unexpected) {
            throw new IllegalStateException("Could not checksum ritual Run", unexpected);
        }
    }

    private static void write(Tag tag, DataOutputStream out, int depth) throws IOException {
        if (depth > 64) throw new Invalid("invalid_ledger");
        out.writeByte(tag.getId());
        if (tag instanceof CompoundTag compound) {
            var keys = new TreeSet<>(compound.getAllKeys());
            if (depth == 0) keys.remove(CHECKSUM);
            out.writeInt(keys.size());
            for (String key : keys) {
                out.writeUTF(key);
                write(compound.get(key), out, depth + 1);
            }
        } else if (tag instanceof ListTag list) {
            out.writeInt(list.size());
            for (Tag value : list) write(value, out, depth + 1);
        } else {
            tag.write(out);
        }
    }
}
