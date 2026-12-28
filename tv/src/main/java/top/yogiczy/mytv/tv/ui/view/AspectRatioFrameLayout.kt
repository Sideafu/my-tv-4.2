package top.yogiczy.mytv.tv.ui.view

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

class AspectRatioFrameLayout(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {
    var aspectRatio: Float = 16f / 9f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        if (width <= 0 || height <= 0 || aspectRatio <= 0f) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val viewWidth: Int
        val viewHeight: Int
        if (width.toFloat() / height > aspectRatio) {
            viewHeight = height
            viewWidth = (height * aspectRatio).toInt()
        } else {
            viewWidth = width
            viewHeight = (width / aspectRatio).toInt()
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(viewWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(viewHeight, MeasureSpec.EXACTLY),
        )
    }
}
