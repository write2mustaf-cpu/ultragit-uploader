package dev.ultragit.uploader

import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Launches the real launcher activity. This is the regression test for the fatal
 * "You need to use a Theme.AppCompat theme" crash: an AppCompatActivity whose theme is not an
 * AppCompat descendant dies in onCreate, which looks like the app opening and closing instantly.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityLaunchTest {

    @Test
    fun `launcher activity reaches the resumed state with a decor view`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse("activity finished during startup", activity.isFinishing)
                assertNotNull(activity.window?.decorView)
            }
        }
    }
}
