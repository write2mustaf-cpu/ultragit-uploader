package dev.ultragit.uploader.testutil

import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/**
 * Closes an in-memory database after the background writes that use it have actually stopped.
 *
 * `scope.cancel()` only *marks* the children cancelled; a log insert already inside Room's lock keeps
 * it, and `close()` then waits on that lock forever — which hangs the whole test run, not one test.
 */
fun closeDatabase(db: RoomDatabase, scope: CoroutineScope? = null) {
    scope?.let { runBlocking { it.coroutineContext.job.cancelAndJoin() } }
    db.close()
}
