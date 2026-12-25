package dev.galaxy.toolbox.data

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.os.Build
import dev.galaxy.toolbox.model.TemperatureReadStatus
import java.io.FileDescriptor

/** Called only on the IO worker; Android errno distinguishes permission, missing source and no-data. */
class AndroidTemperatureFiles : NioTemperatureFiles() {
    override fun read(path: String, limit: Int): TemperatureFileResult {
        var descriptor: FileDescriptor? = null
        return try {
            val flags = OsConstants.O_RDONLY or if (Build.VERSION.SDK_INT >= 27) OsConstants.O_CLOEXEC else 0
            descriptor = Os.open(path, flags, 0)
            text(limit) { bytes, offset -> Os.read(descriptor, bytes, offset, bytes.size - offset) }
        } catch (error: ErrnoException) {
            TemperatureFileResult(null, errnoStatus(error.errno), "errno=${error.errno}")
        } catch (_: SecurityException) { TemperatureFileResult(null, TemperatureReadStatus.PERMISSION_DENIED, "SecurityException") }
        catch (_: Exception) { TemperatureFileResult(null, TemperatureReadStatus.UNAVAILABLE) }
        finally { descriptor?.let { runCatching { Os.close(it) } } }
    }
}
