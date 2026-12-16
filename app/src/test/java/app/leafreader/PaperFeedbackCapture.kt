package app.leafreader

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.WindowManager
import org.robolectric.shadows.ShadowDialog

/** Compose's dialog has a separate window; show it over the actual host view, not an empty canvas. */
internal fun capturePaperDialog(activity:Activity,platformDim:Boolean=false):Bitmap {
    val base=activity.window.decorView
    val dialog=requireNotNull(ShadowDialog.getLatestDialog().window)
    val bitmap=Bitmap.createBitmap(base.width,base.height,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(bitmap)
    base.draw(canvas)
    if(platformDim && dialog.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND!=0)
        canvas.drawColor(Color.argb((255*dialog.attributes.dimAmount).toInt(),0,0,0))
    val origin=IntArray(2)
    val at=IntArray(2)
    base.getLocationOnScreen(origin)
    dialog.decorView.getLocationOnScreen(at)
    canvas.translate((at[0]-origin[0]).toFloat(),(at[1]-origin[1]).toFloat())
    dialog.decorView.draw(canvas)
    return bitmap
}
