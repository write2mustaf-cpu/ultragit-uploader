package dev.ultragit.uploader.util

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.ultragit.uploader.data.db.UltraGitDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashReporterTest {

    private lateinit var context: Context
    private lateinit var db: UltraGitDatabase
    private var previous: Thread.UncaughtExceptionHandler? = null
    private var delegated = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, UltraGitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        previous = Thread.getDefaultUncaughtExceptionHandler()
        CrashReporter.clear(context)
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> delegated++ }
        CrashReporter.install(context, AppLogger(db.logDao(), CoroutineScope(SupervisorJob() + Dispatchers.IO)))
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previous)
        db.close()
    }

    @Test
    fun `a fatal error is written to disk and handed to the previous handler`() {
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(
            Thread.currentThread(),
            IllegalStateException("boom in upload")
        )

        val report = CrashReporter.last(context)
        assertTrue("report exists", report != null)
        assertTrue(report!!.contains("IllegalStateException"))
        assertTrue(report.contains("boom in upload"))
        assertTrue(report.contains("android=34"))
        assertTrue("the OS still gets the crash", delegated == 1)
    }

    @Test
    fun `tokens are scrubbed from the report`() {
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(
            Thread.currentThread(),
            RuntimeException("failed with ghp_1234567890abcdefghijklmnop and github_pat_11ABCDEFG0123456789")
        )

        val report = CrashReporter.last(context)!!
        assertTrue(!report.contains("ghp_1234567890abcdefghijklmnop"))
        assertTrue(!report.contains("github_pat_11ABCDEFG0123456789"))
        assertTrue(report.contains("redacted"))
    }

    @Test
    fun `clearing removes the file`() {
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), RuntimeException("x"))
        assertTrue(File(context.filesDir, "last-crash.txt").isFile)
        CrashReporter.clear(context)
        assertNull(CrashReporter.last(context))
    }
}
