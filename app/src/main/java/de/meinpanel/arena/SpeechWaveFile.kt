package de.meinpanel.arena

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.roundToInt

/** Validates TTS RIFF/WAVE PCM and writes silence + speech as one contiguous PCM16 data chunk. */
internal object SpeechWaveFile {
    // Central setting: real PCM silence, not a delay before opening the audio output.
    const val PRE_ROLL_MS = 1000
    const val CACHE_VERSION = 1
    private const val MAX_SOURCE_BYTES = 32L * 1024 * 1024

    private data class Format(val channels: Int, val rate: Int, val bits: Int, val floating: Boolean) {
        val bytesPerSample get() = bits / 8
        val frameBytes get() = channels * bytesPerSample
    }
    private data class Wave(val format: Format, val dataOffset: Long, val dataBytes: Long)

    fun create(source: File, destination: File) {
        RandomAccessFile(source, "r").use { input ->
            val wave = inspect(input)
            val format = wave.format
            val silenceFrames = format.rate.toLong() * PRE_ROLL_MS / 1000
            val speechFrames = wave.dataBytes / format.frameBytes
            val totalBytes = (silenceFrames + speechFrames) * format.channels * 2
            require(totalBytes + 36 <= Int.MAX_VALUE) { "Sprachdatei ist zu groß." }
            RandomAccessFile(destination, "rw").use { output ->
                output.setLength(0)
                output.writeBytes("RIFF")
                output.le32(totalBytes + 36)
                output.writeBytes("WAVEfmt ")
                output.le32(16)
                output.le16(1) // PCM, signed 16 bit little endian.
                output.le16(format.channels)
                output.le32(format.rate.toLong())
                output.le32(format.rate.toLong() * format.channels * 2)
                output.le16(format.channels * 2)
                output.le16(16)
                output.writeBytes("data")
                output.le32(totalBytes)
                val zeros = ByteArray(8192)
                var remaining = silenceFrames * format.channels * 2
                while (remaining > 0) {
                    checkInterrupted()
                    val count = minOf(remaining, zeros.size.toLong()).toInt()
                    output.write(zeros, 0, count)
                    remaining -= count
                }
                input.seek(wave.dataOffset)
                // Convert explicitly: PCM8 silence is 128; PCM16/24/32 is signed; float is IEEE754.
                // Standard PCM16 TTS keeps every original sample bit-for-bit.
                val buffer = ByteArray(8192 - 8192 % format.frameBytes)
                val converted = ByteArray(buffer.size / format.bytesPerSample * 2)
                remaining = wave.dataBytes
                while (remaining > 0) {
                    checkInterrupted()
                    val count = minOf(remaining, buffer.size.toLong()).toInt()
                    input.readFully(buffer, 0, count)
                    var offset = 0
                    var outOffset = 0
                    while (offset < count) {
                        val sample = sample16(buffer, offset, format)
                        converted[outOffset++] = sample.toByte()
                        converted[outOffset++] = (sample shr 8).toByte()
                        offset += format.bytesPerSample
                    }
                    output.write(converted, 0, outOffset)
                    remaining -= count
                }
                output.fd.sync()
            }
        }
    }

    fun isValid(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { inspect(it) }
        true
    }.getOrDefault(false)

    private fun inspect(input: RandomAccessFile): Wave {
        require(input.length() in 44..MAX_SOURCE_BYTES) { "Ungültige Größe der Sprachdatei." }
        require(input.fourCC() == "RIFF") { "TTS liefert kein unterstütztes RIFF/WAVE-Format." }
        val end = input.u32() + 8
        require(end in 44..input.length())
        require(input.fourCC() == "WAVE")
        var format: Format? = null
        var offset = -1L
        var bytes = 0L
        while (input.filePointer + 8 <= end) {
            val kind = input.fourCC()
            val size = input.u32()
            val start = input.filePointer
            require(size <= end - start) { "Unvollständige Sprachdatei." }
            if (kind == "fmt ") {
                require(size in 16..4096)
                var encoding = input.u16()
                val channels = input.u16()
                val rate = input.u32()
                val byteRate = input.u32()
                val alignment = input.u16()
                val bits = input.u16()
                if (encoding == 0xfffe) { // WAVE_FORMAT_EXTENSIBLE, only PCM or IEEE float subtypes.
                    require(size >= 40)
                    require(input.u16() >= 22)
                    val validBits = input.u16()
                    require(validBits == 0 || validBits == bits)
                    input.u32() // Channel mask does not change the interleaved sample layout.
                    val guid = ByteArray(16).also(input::readFully)
                    require(guid.copyOfRange(1, 16).contentEquals(byteArrayOf(
                        0, 0, 0, 0, 0, 0x10, 0, 0x80.toByte(), 0, 0, 0xaa.toByte(), 0, 0x38, 0x9b.toByte(), 0x71)))
                    encoding = guid[0].toInt() and 255
                }
                require(channels in 1..2 && rate in 8000..192000)
                require((encoding == 1 && bits in listOf(8, 16, 24, 32)) ||
                    (encoding == 3 && bits == 32)) { "Nicht unterstütztes TTS-Audioformat." }
                require(alignment == channels * bits / 8 && byteRate == rate * alignment)
                format = Format(channels, rate.toInt(), bits, encoding == 3)
            } else if (kind == "data") {
                require(offset < 0) { "Mehrere PCM-Datenblöcke werden nicht unterstützt." }
                offset = start
                bytes = size
            }
            input.seek(start + size + (size and 1))
        }
        val found = requireNotNull(format) { "Audioformat fehlt." }
        require(offset >= 0 && bytes > 0 && bytes % found.frameBytes == 0L) { "PCM-Sprachdaten fehlen oder sind unvollständig." }
        return Wave(found, offset, bytes)
    }

    private fun sample16(data: ByteArray, offset: Int, format: Format): Int {
        fun u(index: Int) = data[offset + index].toInt() and 255
        if (format.floating) {
            val value = Float.fromBits(u(0) or (u(1) shl 8) or (u(2) shl 16) or (u(3) shl 24))
            return if (!value.isFinite()) 0 else (value.coerceIn(-1f, 1f) * 32768f)
                .roundToInt().coerceIn(-32768, 32767)
        }
        return when (format.bits) {
            8 -> (u(0) - 128) shl 8
            16 -> (u(0) or (u(1) shl 8)).toShort().toInt()
            24 -> (u(0) or (u(1) shl 8) or (u(2) shl 16)).shl(8).shr(16)
            32 -> (u(0) or (u(1) shl 8) or (u(2) shl 16) or (u(3) shl 24)) shr 16
            else -> error("Unsupported PCM.")
        }
    }
    private fun RandomAccessFile.fourCC() = String(ByteArray(4).also { readFully(it) }, Charsets.US_ASCII)
    private fun RandomAccessFile.u16() = readUnsignedByte() or (readUnsignedByte() shl 8)
    private fun RandomAccessFile.u32() = u16().toLong() or (u16().toLong() shl 16)
    private fun RandomAccessFile.le16(value: Int) { write(value and 255); write(value shr 8 and 255) }
    private fun RandomAccessFile.le32(value: Long) { le16(value.toInt()); le16((value shr 16).toInt()) }
    private fun checkInterrupted() { check(!Thread.currentThread().isInterrupted) { "Sprachaufbereitung abgebrochen." } }
}
