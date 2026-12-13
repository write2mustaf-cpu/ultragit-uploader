package dev.ultragit.uploader.util

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import dev.ultragit.uploader.IShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.coroutines.resume

/**
 * Optional Shizuku integration. Everything here is guarded: when Shizuku is missing, denied or
 * broken the app simply falls back to normal SAF access. Root is never requested.
 */
object ShizukuBridge {

    private const val REQUEST_CODE = 4102
    @Volatile
    private var boundService: IShellService? = null
    private var connection: ServiceConnection? = null
    private var boundArgs: Shizuku.UserServiceArgs? = null
    private var contextRef: Context? = null

    fun isAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean = runCatching {
        isAvailable() && (Shizuku.isPreV11() || Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
    }.getOrDefault(false)

    fun requestPermission(onResult: (granted: Boolean) -> Unit) {
        if (!isAvailable()) {
            onResult(false)
            return
        }
        if (hasPermission()) {
            onResult(true)
            return
        }
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != REQUEST_CODE) return
                runCatching { Shizuku.removeRequestPermissionResultListener(this) }
                onResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        runCatching {
            Shizuku.addRequestPermissionResultListener(listener)
            Shizuku.requestPermission(REQUEST_CODE)
        }.onFailure { onResult(false) }
    }

    suspend fun exec(context: Context, command: String): String? {
        val service = bind(context) ?: return null
        return runCatching { service.exec(command) }.getOrNull()
    }

    /**
     * Copies a path that SAF cannot reach (for example another app's data dir) into our cache,
     * using shell privileges granted through Shizuku.
     */
    suspend fun copyToCache(context: Context, path: String, target: File): Boolean {
        val service = bind(context) ?: return false
        return runCatching { service.copyFile(path, target.absolutePath) }.getOrDefault(false)
    }

    fun unbind() {
        val conn = connection ?: return
        val args = boundArgs
        if (args != null) {
            runCatching { Shizuku.unbindUserService(args, conn, true) }
        }
        connection = null
        boundArgs = null
        boundService = null
    }

    private suspend fun bind(context: Context): IShellService? {
        contextRef = context.applicationContext
        boundService?.let { return it }
        if (!isAvailable() || !hasPermission()) return null
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(15_000L) {
                suspendCancellableCoroutine<IShellService?> { continuation ->
                    val conn = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                            val service = runCatching { IShellService.Stub.asInterface(binder) }.getOrNull()
                            boundService = service
                            if (continuation.isActive) continuation.resume(service)
                        }

                        override fun onServiceDisconnected(name: ComponentName?) {
                            boundService = null
                        }
                    }
                    connection = conn
                    val args = Shizuku.UserServiceArgs(
                        ComponentName(context.packageName, ShellUserService::class.java.name)
                    )
                        .daemon(false)
                        .processNameSuffix("shell")
                        .debuggable(false)
                        .version(1)
                    boundArgs = args
                    runCatching { Shizuku.bindUserService(args, conn) }
                        .onFailure { if (continuation.isActive) continuation.resume(null) }
                }
            }
        }
    }
}
