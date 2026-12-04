package app.echostone.core.files

import app.echostone.core.crypto.Crypto
import app.echostone.core.protocol.Content
import app.echostone.core.protocol.FileKind
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.BitSet

object FileChunker {
    const val CHUNK_SIZE = 24 * 1024
    const val MAX_FILE_SIZE = 25L * 1024 * 1024

    fun chunkCount(size: Long, chunkSize: Int = CHUNK_SIZE): Int =
        if (size == 0L) 0 else ((size + chunkSize - 1) / chunkSize).toInt()

    fun sha256(file: File): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest()
    }

    fun createOffer(file: File, displayName: String, mimeType: String, kind: FileKind, caption: String? = null): Content.FileOffer {
        require(file.length() <= MAX_FILE_SIZE) { "file larger than ${MAX_FILE_SIZE / (1024 * 1024)} MB" }
        return Content.FileOffer(
            transferId = Crypto.random(12).joinToString("") { "%02x".format(it) },
            fileName = displayName, mimeType = mimeType, size = file.length(), chunkSize = CHUNK_SIZE,
            chunkCount = chunkCount(file.length()), sha256 = sha256(file), kind = kind, caption = caption,
        )
    }

    fun readChunk(file: File, offer: Content.FileOffer, index: Int): Content.FileChunk {
        require(index in 0 until offer.chunkCount)
        RandomAccessFile(file, "r").use { raf ->
            val offset = index.toLong() * offer.chunkSize
            val len = minOf(offer.chunkSize.toLong(), offer.size - offset).toInt()
            val data = ByteArray(len)
            raf.seek(offset); raf.readFully(data)
            return Content.FileChunk(offer.transferId, index, data)
        }
    }
}

/**
 * Receives chunks in any order, writes them in place, and tracks which ones arrived.
 * The bitmap can be persisted so an interrupted transfer resumes after restart.
 */
class ChunkAssembler(private val target: File, val offer: Content.FileOffer, bitmap: ByteArray? = null) {
    private val received: BitSet = bitmap?.let { BitSet.valueOf(it) } ?: BitSet(offer.chunkCount)

    init {
        if (!target.exists()) {
            target.parentFile?.mkdirs()
            RandomAccessFile(target, "rw").use { it.setLength(offer.size) }
        }
    }

    val receivedCount: Int @Synchronized get() = received.cardinality()
    val isComplete: Boolean @Synchronized get() = received.cardinality() == offer.chunkCount
    val progress: Float get() = if (offer.chunkCount == 0) 1f else receivedCount.toFloat() / offer.chunkCount

    /** Returns true if the chunk was new and written. */
    @Synchronized
    fun accept(chunk: Content.FileChunk): Boolean {
        if (chunk.transferId != offer.transferId) return false
        if (chunk.index !in 0 until offer.chunkCount || received.get(chunk.index)) return false
        val offset = chunk.index.toLong() * offer.chunkSize
        val expected = minOf(offer.chunkSize.toLong(), offer.size - offset).toInt()
        if (chunk.data.size != expected) return false
        RandomAccessFile(target, "rw").use { raf -> raf.seek(offset); raf.write(chunk.data) }
        received.set(chunk.index)
        return true
    }

    @Synchronized fun bitmap(): ByteArray = received.toByteArray()
    @Synchronized fun missing(): List<Int> = (0 until offer.chunkCount).filter { !received.get(it) }

    /** Verifies the whole file against the SHA-256 announced in the offer. */
    fun verify(): Boolean = isComplete && FileChunker.sha256(target).contentEquals(offer.sha256)
}
