package dev.ultragit.uploader.testutil

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import java.io.File
import java.io.FileOutputStream

/** Draws the live decor view to `build/screenshots/<name>.png`. */
fun capture(activity: Activity, name: String) {
    val view: View = activity.window.decorView
    view.measure(
        View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY)
    )
    view.layout(0, 0, view.width, view.height)
    val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    val dir = File("build/screenshots").apply { mkdirs() }
    FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("screenshot $name ${bitmap.width}x${bitmap.height}")
}

/**
 * Draws the newest dialog window. A Compose `Dialog` lives in its own window, so the activity's
 * decor view never contains it.
 */
fun captureDialog(name: String) {
    val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        ?: error("no dialog has been shown")
    val view = dialog.window?.decorView ?: error("dialog has no window")
    if (view.width == 0 || view.height == 0) {
        // A window that has not been through a layout pass yet still has content to measure.
        val metrics = view.resources.displayMetrics
        view.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.AT_MOST)
        )
    } else {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(view.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(view.height, View.MeasureSpec.EXACTLY)
        )
    }
    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    val dir = File("build/screenshots").apply { mkdirs() }
    FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    println("screenshot $name ${bitmap.width}x${bitmap.height}")
}
