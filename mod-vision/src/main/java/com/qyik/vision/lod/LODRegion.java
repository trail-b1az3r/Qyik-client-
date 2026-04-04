package com.qyik.vision.lod;

import com.qyik.vision.QyikVision;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A 32x32 chunk region of LOD data, analogous to Minecraft's region files.
 * Handles file I/O for saving/loading LOD data to disk as compressed .qvision files.
 * Thread-safe for concurrent read/write access.
 */
public class LODRegion {

    /** Region size in chunks (32x32). */
    public static final int REGION_SIZE = 32;

    /** File extension for LOD region data. */
    public static final String FILE_EXTENSION = ".qvision";

    /** Magic bytes for file format identification. */
    private static final int MAGIC = 0x51564953; // "QVIS"

    /** File format version. */
    private static final int FORMAT_VERSION = 1;

    /** Region position in region coordinates. */
    private final int regionX;
    private final int regionZ;

    /** Stored LOD chunks indexed by local position (0-31, 0-31). */
    private final ConcurrentHashMap<Integer, LODChunk> chunks;

    /** Read-write lock for file I/O operations. */
    private final ReadWriteLock ioLock;

    /** Whether any chunk in this region has been modified since last save. */
    private volatile boolean dirty;

    /** Last time this region was accessed (for cache eviction). */
    private volatile long lastAccessTime;

    public LODRegion(int regionX, int regionZ) {
        this.regionX = regionX;
        this.regionZ = regionZ;
        this.chunks = new ConcurrentHashMap<>(64);
        this.ioLock = new ReentrantReadWriteLock();
        this.dirty = false;
        this.lastAccessTime = System.currentTimeMillis();
    }

    /**
     * Get the LOD chunk at the specified local position within this region.
     *
     * @param localX Local chunk X (0-31)
     * @param localZ Local chunk Z (0-31)
     * @return The LOD chunk, or null if not loaded
     */
    public LODChunk getChunk(int localX, int localZ) {
        lastAccessTime = System.currentTimeMillis();
        return chunks.get(packLocal(localX, localZ));
    }

    /**
     * Put a LOD chunk at the specified local position.
     *
     * @param localX Local chunk X (0-31)
     * @param localZ Local chunk Z (0-31)
     * @param chunk  The LOD chunk data
     */
    public void putChunk(int localX, int localZ, LODChunk chunk) {
        chunks.put(packLocal(localX, localZ), chunk);
        dirty = true;
        lastAccessTime = System.currentTimeMillis();
    }

    /**
     * Remove a LOD chunk at the specified local position.
     */
    public LODChunk removeChunk(int localX, int localZ) {
        LODChunk removed = chunks.remove(packLocal(localX, localZ));
        if (removed != null) dirty = true;
        return removed;
    }

    /**
     * Get the number of populated chunks in this region.
     */
    public int getChunkCount() {
        return chunks.size();
    }

    /**
     * Check if this region is empty (no chunks loaded).
     */
    public boolean isEmpty() {
        return chunks.isEmpty();
    }

    /**
     * Save this region to disk as a compressed .qvision file.
     *
     * @param directory The directory to save to
     * @return true if saved successfully
     */
    public boolean saveToDisk(Path directory) {
        if (!dirty && chunks.isEmpty()) return true;

        ioLock.writeLock().lock();
        try {
            Files.createDirectories(directory);
            Path filePath = directory.resolve(getFileName());

            try (OutputStream fos = Files.newOutputStream(filePath);
                 BufferedOutputStream bos = new BufferedOutputStream(fos);
                 DataOutputStream headerOut = new DataOutputStream(bos)) {

                // Write header (uncompressed)
                headerOut.writeInt(MAGIC);
                headerOut.writeInt(FORMAT_VERSION);
                headerOut.writeInt(regionX);
                headerOut.writeInt(regionZ);
                headerOut.writeInt(chunks.size());
                headerOut.flush();

                // Write chunk data (compressed)
                try (DeflaterOutputStream deflater = new DeflaterOutputStream(bos);
                     DataOutputStream dataOut = new DataOutputStream(deflater)) {

                    for (var entry : chunks.entrySet()) {
                        int key = entry.getKey();
                        LODChunk chunk = entry.getValue();

                        if (chunk.isPopulated()) {
                            byte[] chunkData = chunk.serialize();
                            dataOut.writeInt(key);
                            dataOut.writeInt(chunkData.length);
                            dataOut.write(chunkData);
                        }
                    }

                    dataOut.flush();
                }
            }

            dirty = false;
            return true;
        } catch (IOException e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to save region ({}, {})", regionX, regionZ, e);
            return false;
        } finally {
            ioLock.writeLock().unlock();
        }
    }

    /**
     * Load this region from disk.
     *
     * @param directory The directory to load from
     * @return true if loaded successfully
     */
    public boolean loadFromDisk(Path directory) {
        Path filePath = directory.resolve(getFileName());
        if (!Files.exists(filePath)) return false;

        ioLock.readLock().lock();
        try (InputStream fis = Files.newInputStream(filePath);
             BufferedInputStream bis = new BufferedInputStream(fis);
             DataInputStream headerIn = new DataInputStream(bis)) {

            // Read and validate header
            int magic = headerIn.readInt();
            if (magic != MAGIC) {
                QyikVision.LOGGER.warn("[QyikVision] Invalid file magic for region ({}, {})", regionX, regionZ);
                return false;
            }

            int version = headerIn.readInt();
            if (version != FORMAT_VERSION) {
                QyikVision.LOGGER.warn("[QyikVision] Unsupported format version {} for region ({}, {})",
                    version, regionX, regionZ);
                return false;
            }

            int fileRegionX = headerIn.readInt();
            int fileRegionZ = headerIn.readInt();
            int chunkCount = headerIn.readInt();

            if (fileRegionX != regionX || fileRegionZ != regionZ) {
                QyikVision.LOGGER.warn("[QyikVision] Region position mismatch in file");
                return false;
            }

            // Read compressed chunk data
            try (InflaterInputStream inflater = new InflaterInputStream(bis);
                 DataInputStream dataIn = new DataInputStream(inflater)) {

                for (int i = 0; i < chunkCount; i++) {
                    int key = dataIn.readInt();
                    int dataLength = dataIn.readInt();
                    byte[] chunkData = new byte[dataLength];
                    dataIn.readFully(chunkData);

                    LODChunk chunk = LODChunk.deserialize(chunkData);
                    chunks.put(key, chunk);
                }
            }

            dirty = false;
            lastAccessTime = System.currentTimeMillis();
            return true;

        } catch (IOException e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to load region ({}, {})", regionX, regionZ, e);
            return false;
        } finally {
            ioLock.readLock().unlock();
        }
    }

    /**
     * Get the file name for this region.
     */
    public String getFileName() {
        return "r." + regionX + "." + regionZ + FILE_EXTENSION;
    }

    private static int packLocal(int localX, int localZ) {
        return (localX & 31) | ((localZ & 31) << 5);
    }

    // --- Getters ---

    public int getRegionX() { return regionX; }
    public int getRegionZ() { return regionZ; }
    public boolean isDirty() { return dirty; }
    public long getLastAccessTime() { return lastAccessTime; }

    /**
     * Iterate over all chunks in this region.
     */
    public void forEachChunk(ChunkConsumer consumer) {
        chunks.forEach((key, chunk) -> {
            int localX = key & 31;
            int localZ = (key >> 5) & 31;
            consumer.accept(localX, localZ, chunk);
        });
    }

    @FunctionalInterface
    public interface ChunkConsumer {
        void accept(int localX, int localZ, LODChunk chunk);
    }
}
