package com.lrtwjhs.lanjuan.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 索引快照的紧凑二进制读写（纯 Java，可桌面测试）。
 * 结构：魔数 + 版本 + 保存时间 + 条数 + 每条（名、路径、是否目录、大小、修改时间）。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class IndexCodec {

    private static final int MAGIC = 0x4C4A4944; // 'LJID'
    private static final int VERSION = 1;
    private static final int MAX_ENTRIES = 2_000_000;

    private IndexCodec() {
    }

    public static void write(OutputStream raw, List<FileEntry> entries) throws IOException {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(raw, 64 * 1024));
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeLong(System.currentTimeMillis());
        out.writeInt(entries.size());
        for (FileEntry entry : entries) {
            out.writeUTF(entry.name);
            out.writeUTF(entry.path);
            out.writeBoolean(entry.directory);
            out.writeLong(entry.size);
            out.writeLong(entry.modified);
        }
        out.flush();
    }

    public static Snapshot read(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(raw, 64 * 1024));
        int magic = in.readInt();
        if (magic != MAGIC) {
            throw new IOException("索引文件标识不符");
        }
        int version = in.readInt();
        if (version != VERSION) {
            throw new IOException("索引文件版本不支持：" + version);
        }
        long savedAt = in.readLong();
        int count = in.readInt();
        if (count < 0 || count > MAX_ENTRIES) {
            throw new IOException("索引条数异常：" + count);
        }
        List<FileEntry> entries = new ArrayList<>(Math.min(count, 1 << 19));
        for (int i = 0; i < count; i++) {
            String name = in.readUTF();
            String path = in.readUTF();
            boolean dir = in.readBoolean();
            long size = in.readLong();
            long modified = in.readLong();
            entries.add(new FileEntry(name, path, dir, size, modified));
        }
        return new Snapshot(entries, savedAt);
    }

    public static final class Snapshot {
        public final List<FileEntry> entries;
        public final long savedAt;

        public Snapshot(List<FileEntry> entries, long savedAt) {
            this.entries = entries;
            this.savedAt = savedAt;
        }
    }
}
