package dev.galaxy.toolbox.data

import dev.galaxy.toolbox.model.*
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.Paths

/** [failure] is what the system calls the problem; it belongs in exported reports only. [detail] explains it to people. */
data class TemperatureFileResult(val raw: String?, val status: TemperatureReadStatus, val failure: String = "", val detail: String = "")
data class TemperatureDirectoryResult(val paths: List<String>, val status: TemperatureReadStatus, val failure: String = "")
interface TemperatureFiles {
    fun read(path: String): TemperatureFileResult
    /** For longer files such as /proc/cpuinfo, which the kernel hands out in several pieces. */
    fun read(path: String, limit: Int): TemperatureFileResult = read(path)
    fun list(path: String): TemperatureDirectoryResult
    fun canonical(path: String): String
}
open class NioTemperatureFiles : TemperatureFiles {
    override fun read(path: String): TemperatureFileResult = read(path, SHORT)
    override fun read(path: String, limit: Int): TemperatureFileResult = try {
        Files.newInputStream(Paths.get(path)).use { input ->
            text(limit) { bytes, offset -> input.read(bytes, offset, bytes.size - offset) }
        }
    } catch (error: Exception) { TemperatureFileResult(null, fileFailure(error), error.javaClass.simpleName) }
    override fun list(path: String): TemperatureDirectoryResult = try {
        Files.newDirectoryStream(Paths.get(path)).use { stream -> TemperatureDirectoryResult(stream.take(1024).map { it.toString() }, TemperatureReadStatus.OK) }
    } catch (error: Exception) { TemperatureDirectoryResult(emptyList(), fileFailure(error), error.javaClass.simpleName) }
    /** Some sources are not files, for example the battery broadcast; their name is their identity. */
    override fun canonical(path: String): String = runCatching { Paths.get(path).toRealPath().toString() }
        .recoverCatching { Paths.get(path).toAbsolutePath().normalize().toString() }.getOrDefault(path)
    companion object {
        /** Sensor nodes answer with one short read; reading them again could trigger another measurement. */
        internal const val SHORT = 4096
        internal inline fun text(limit: Int, read: (ByteArray, Int) -> Int): TemperatureFileResult {
            val bytes = ByteArray(limit)
            var size = 0
            do {
                val count = read(bytes, size)
                if (count > 0) size += count
            } while (count > 0 && limit > SHORT && size < limit)
            val raw = String(bytes, 0, size, Charsets.UTF_8).trim()
            return TemperatureFileResult(raw, if (raw.isEmpty()) TemperatureReadStatus.NO_DATA else TemperatureReadStatus.OK)
        }
        internal fun fileFailure(error: Exception) = when (error) {
            is AccessDeniedException, is SecurityException -> TemperatureReadStatus.PERMISSION_DENIED
            is NoSuchFileException, is NotDirectoryException -> TemperatureReadStatus.NOT_FOUND
            else -> TemperatureReadStatus.UNAVAILABLE
        }
        // Linux errno values are stable on Android. Unknown errors are never guessed from error text.
        internal fun errnoStatus(errno: Int) = when (errno) {
            1, 13 -> TemperatureReadStatus.PERMISSION_DENIED // EPERM, EACCES
            2, 20 -> TemperatureReadStatus.NOT_FOUND // ENOENT, ENOTDIR
            11, 16, 61 -> TemperatureReadStatus.NO_DATA // EAGAIN, EBUSY (sleeping CPU core), ENODATA
            else -> TemperatureReadStatus.UNAVAILABLE
        }
    }
}
object TemperatureConversion {
    fun observation(descriptor: TemperatureDescriptor, result: TemperatureFileResult, atMs: Long,
        overrideStatus: TemperatureReadStatus? = null, explanation: String = ""): TemperatureReading {
        val raw = result.raw?.substringBefore('\n')?.trim()
        val number = if (descriptor.declaredUnit == TemperatureUnit.CELSIUS) raw?.toDoubleOrNull()?.takeIf { it.isFinite() }
            else raw?.toLongOrNull()?.toDouble()
        val status = overrideStatus ?: if (result.status == TemperatureReadStatus.OK && number == null) TemperatureReadStatus.UNPARSABLE else result.status
        val celsius = if (status == TemperatureReadStatus.OK && descriptor.classification.kind in listOf(TemperatureKind.MEASUREMENT, TemperatureKind.THRESHOLD))
            descriptor.declaredUnit.divisor?.let { divisor -> number?.div(divisor) } else null
        return TemperatureReading(descriptor, raw, celsius, status, atMs, if (status == TemperatureReadStatus.OK) atMs else null,
            if (status == TemperatureReadStatus.OK) celsius else null, listOf(result.detail, explanation).filter { it.isNotBlank() }.joinToString("；"),
            result.failure)
    }
}
