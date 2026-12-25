package com.lbp.recomp;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.InflaterInputStream;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Unpacks Sony's official update on the device: the package (.pkg), the program in it (EBOOT.BIN) and patch.sdat.
 * It holds no keys: Keys reads them from RPCS3's public source, which UpdateDownload fetches. Results are only as good as
 * the SHA-256 in game_files.txt says; GameImport checks that. No Android classes, so GameImportTest runs on a PC.
 */
final class Ps3Files {
    private Ps3Files() { }

    static final class Keys {
        final byte[] pkg, klicKey, klicFree, sdat, edat0, selfKey, selfIv;

        /** From key_vault.h and key_vault.cpp; the program needs the NPDRM pair of key revision 1. */
        Keys(String header, String source) throws IOException {
            pkg = array(header, "PKG_AES_KEY");
            klicKey = array(header, "NP_KLIC_KEY");
            klicFree = array(header, "NP_KLIC_FREE");
            sdat = array(header, "SDAT_KEY");
            edat0 = array(header, "EDAT_KEY_0");
            Matcher m = Pattern.compile("0x0*1,\\s*KEY_NPDRM,\\s*\"([0-9A-Fa-f]{64})\",\\s*\"([0-9A-Fa-f]{32})\"").matcher(source);
            if (!m.find()) throw new IOException("the program's key is not in the key file");
            selfKey = bytes(m.group(1));
            selfIv = bytes(m.group(2));
        }

        private static byte[] array(String header, String name) throws IOException {
            // Every bracket escaped: Android's patterns are stricter than a PC's.
            Matcher m = Pattern.compile("\\b" + name + "\\s*\\[[^\\]]*\\]\\s*=?\\s*\\{([^\\}]*)\\}").matcher(header);
            byte[] key = m.find() ? bytes(m.group(1).replaceAll("0x|[^0-9A-Fa-fx]", "")) : new byte[0];
            if (key.length != 16) throw new IOException(name + " is not in the key file");
            return key;
        }

        private static byte[] bytes(String hex) {
            byte[] b = new byte[hex.length() / 2];
            for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
            return b;
        }
    }

    /** A package as a PS3 downloads it. */
    static final class Pkg implements Closeable {
        private final FileChannel in;
        private final Keys keys;
        private final byte[] iv;
        private final long data;
        /** Offset and size by path. */
        final Map<String, long[]> files = new HashMap<>();

        Pkg(FileChannel in, Keys keys) throws IOException {
            this.in = in;
            this.keys = keys;
            try {
                ByteBuffer h = read(0, 0x80);
                if (h.getInt(0) != 0x7F504B47 || h.getInt(4) != 0x80000001) throw new IOException("not an official PS3 package");
                int count = h.getInt(0x14);
                data = h.getLong(0x20);
                iv = Arrays.copyOfRange(h.array(), 0x70, 0x80);
                if (count < 0 || count > 10000) throw new IOException("damaged package");
                for (int i = 0; i < count; i++) {
                    ByteBuffer e = plain(i * 32L, 32);
                    int nameSize = e.getInt(4);
                    if (nameSize < 0 || nameSize > 1024) throw new IOException("damaged package");
                    if ((e.getInt(24) & 0xFF) == 4) continue;      // a folder
                    files.put(new String(plain(e.getInt(0) & 0xFFFFFFFFL, nameSize).array(), StandardCharsets.UTF_8),
                            new long[] { e.getLong(8), e.getLong(16) });
                }
            } catch (IOException | RuntimeException e) {
                in.close();
                throw e;
            }
        }

        byte[] bytes(String path) throws IOException {
            long[] at = files.get(path);
            if (at[1] < 0 || at[1] > 64 << 20) throw new IOException("damaged package");
            return plain(at[0], (int) at[1]).array();
        }

        void copy(String path, OutputStream out) throws IOException {
            long[] at = files.get(path);
            for (long done = 0; done < at[1]; ) {
                byte[] part = plain(at[0] + done, (int) Math.min(at[1] - done, 1 << 20)).array();
                out.write(part);
                done += part.length;
            }
        }

        private ByteBuffer plain(long at, int size) throws IOException {
            int skip = (int) (at & 15);
            byte[] raw = read(data + at - skip, skip + size).array();
            byte[] counter = new java.math.BigInteger(1, iv).add(java.math.BigInteger.valueOf(at >> 4)).toByteArray();
            byte[] start = new byte[16];
            int n = Math.min(16, counter.length);
            System.arraycopy(counter, counter.length - n, start, 16 - n, n);
            byte[] all = aes("CTR", Cipher.DECRYPT_MODE, keys.pkg, start, raw, 0, raw.length);
            return ByteBuffer.wrap(skip == 0 ? all : Arrays.copyOfRange(all, skip, all.length));
        }

        private ByteBuffer read(long at, int size) throws IOException {
            ByteBuffer b = ByteBuffer.allocate(size);
            while (b.hasRemaining()) if (at < 0 || in.read(b, at + b.position()) <= 0) throw new IOException("the package is cut off");
            return b;
        }

        @Override public void close() throws IOException { in.close(); }
    }

    /** The plain program (ELF) in an encrypted EBOOT.BIN of a free update: network type, licence 3, key revision 1. */
    static byte[] program(byte[] self, Keys k) throws IOException {
        try {
            ByteBuffer b = ByteBuffer.wrap(self);
            if (b.getInt(0) != 0x53434500 || b.getShort(8) != 1) throw new IOException("not the update's program");
            int meta = 0x20 + b.getInt(0xC), headers = (int) b.getLong(0x10);
            int elf = (int) b.getLong(0x30), segments = (int) b.getLong(0x38), sections = (int) b.getLong(0x40);

            byte[] licence = aes("ECB", Cipher.DECRYPT_MODE, k.klicKey, null, k.klicFree, 0, 16);
            byte[] info = aes("CBC", Cipher.DECRYPT_MODE, licence, new byte[16], self, meta, 0x40);
            info = aes("CBC", Cipher.DECRYPT_MODE, k.selfKey, k.selfIv, info, 0, 0x40);
            ByteBuffer m = ByteBuffer.wrap(aes("CTR", Cipher.DECRYPT_MODE, Arrays.copyOf(info, 16), Arrays.copyOfRange(info, 32, 48),
                    self, meta + 0x40, headers - meta - 0x40));

            int segmentAt = (int) b.getLong(elf + 0x20), sectionAt = (int) b.getLong(elf + 0x28);
            int segmentBytes = b.getShort(elf + 0x38) * 0x38, sectionBytes = b.getShort(elf + 0x3C) * 0x40;
            byte[] out = new byte[sectionAt + sectionBytes];
            System.arraycopy(self, elf, out, 0, 0x40);
            System.arraycopy(self, segments, out, segmentAt, segmentBytes);
            System.arraycopy(self, sections, out, sectionAt, sectionBytes);
            int count = m.getInt(0xC), keys = 0x20 + count * 0x30;
            for (int at = 0x20; at < keys; at += 0x30) {
                if (m.getInt(at + 0x10) != 2) continue;             // not a segment
                byte[] part = Arrays.copyOfRange(self, (int) m.getLong(at), (int) (m.getLong(at) + m.getLong(at + 8)));
                if (m.getInt(at + 0x20) == 3) {
                    int key = keys + m.getInt(at + 0x24) * 16, iv = keys + m.getInt(at + 0x28) * 16;
                    part = aes("CTR", Cipher.DECRYPT_MODE, Arrays.copyOfRange(m.array(), key, key + 16), Arrays.copyOfRange(m.array(), iv, iv + 16), part, 0, part.length);
                }
                int segment = segments + m.getInt(at + 0x14) * 0x38, to = (int) b.getLong(segment + 8), size = (int) b.getLong(segment + 0x20);
                if (m.getInt(at + 0x2C) == 2) {
                    try (InflaterInputStream z = new InflaterInputStream(new ByteArrayInputStream(part))) {
                        for (int n; size > 0 && (n = z.read(out, to, size)) > 0; size -= n) to += n;
                    }
                } else {
                    System.arraycopy(part, 0, out, to, size);
                }
            }
            return out;
        } catch (IndexOutOfBoundsException | IllegalArgumentException | NegativeArraySizeException | BufferUnderflowException e) {
            throw new IOException("the update's program is damaged", e);
        }
    }

    /** patch.sdat without its encryption, as a PS3 (and RPCS3) reads it. The layout is the one in ps3recomp's sdata_decrypt.h. */
    static byte[] sdat(byte[] file, Keys k) throws IOException {
        try {
            ByteBuffer b = ByteBuffer.wrap(file);
            int flags = b.getInt(0x80), block = b.getInt(0x84);
            // 0x01000000: no licence needed; 0x20: a 32-byte record before every block; 0x08: encrypted block keys; 0x01: compressed.
            if (b.getInt(0) != 0x4E504400 || (flags & 0x01000029) != 0x01000028 || block <= 0) throw new IOException("unknown kind of patch.sdat");
            byte[] digest = Arrays.copyOfRange(file, 0x40, 0x50), key = Arrays.copyOfRange(file, 0x60, 0x70);
            byte[] id = key.clone();
            for (int i = 0; i < 16; i++) key[i] ^= k.sdat[i];
            byte[] out = new byte[(int) b.getLong(0x88)];
            for (int n = 0, at = 0x120, to = 0; to < out.length; n++, at += block + 0x20, to += block) {
                ByteBuffer.wrap(id).putInt(12, n);
                byte[] blockKey = aes("ECB", Cipher.ENCRYPT_MODE, key, null, id, 0, 16);
                blockKey = aes("CBC", Cipher.DECRYPT_MODE, k.edat0, new byte[16], blockKey, 0, 16);
                int size = Math.min(block, out.length - to);
                System.arraycopy(aes("CBC", Cipher.DECRYPT_MODE, blockKey, digest, file, at, (size + 15) & ~15), 0, out, to, size);
            }
            return out;
        } catch (IndexOutOfBoundsException | IllegalArgumentException | NegativeArraySizeException e) {
            throw new IOException("patch.sdat is damaged", e);
        }
    }

    private static byte[] aes(String mode, int direction, byte[] key, byte[] iv, byte[] in, int at, int size) throws IOException {
        try {
            Cipher c = Cipher.getInstance("AES/" + mode + "/NoPadding");
            c.init(direction, new SecretKeySpec(key, "AES"), iv == null ? null : new IvParameterSpec(iv));
            return c.doFinal(in, at, size);
        } catch (GeneralSecurityException e) {
            throw new IOException(e);
        }
    }
}
