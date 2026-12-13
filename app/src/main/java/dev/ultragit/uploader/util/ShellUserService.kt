package dev.ultragit.uploader.util

import android.app.Service
import android.content.Intent
import android.os.IBinder
import dev.ultragit.uploader.IShellService
import java.io.File

/**
 * Runs inside the Shizuku (shell/root) process. Only reachable through the Shizuku binder, which is
 * gated by an explicit user permission prompt. No command is executed without that grant.
 */
class ShellUserService : Service() {

    private val binder = object : IShellService.Stub() {
        override fun exec(command: String): String {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val code = process.waitFor()
            return if (code == 0) output else "$output\n[exit $code]"
        }

        override fun copyFile(source: String, target: String): Boolean = runCatching {
            val input = File(source)
            if (!input.exists()) return@runCatching false
            val output = File(target)
            output.parentFile?.mkdirs()
            input.inputStream().use { from ->
                output.outputStream().use { to -> from.copyTo(to, 256 * 1024) }
            }
            true
        }.getOrDefault(false)
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
