package com.personal.assistant.ui

import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.sp
import androidx.core.widget.doAfterTextChanged
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.OverScroller

// Real Android views, so a long press opens the system toolbar with every action other apps offer.

@Composable
fun NativeSelectableText(
    text: String, color: Color, modifier: Modifier = Modifier,
    family: FontFamily = FontFamily.SansSerif, lineScale: Float = 1.15f
) {
    val px = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.toPx() }
    AndroidView(
        modifier = modifier,
        factory = { TextView(it).apply { setTextIsSelectable(true); textDirection = View.TEXT_DIRECTION_FIRST_STRONG } },
        update = { v ->
            if (v.text.toString() != text) v.text = text
            v.setTextColor(color.toArgb())
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
            v.typeface = when (family) {
                FontFamily.Serif -> Typeface.SERIF
                FontFamily.Monospace -> Typeface.MONOSPACE
                else -> Typeface.SANS_SERIF
            }
            v.setLineSpacing(0f, lineScale)
        }
    )
}

@Composable
fun NativeInput(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val px = with(LocalDensity.current) { 16.sp.toPx() }
    AndroidView(
        modifier = modifier,
        factory = {
            FlingEditText(it).apply {
                background = null
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                maxLines = 5
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                doAfterTextChanged { s -> onChange(s.toString()) }
            }
        },
        update = { v ->
            if (v.text.toString() != value) {
                v.setText(value)
                v.setSelection(v.text.length)
            }
            v.hint = hint
            v.setTextColor(color)
            v.setHintTextColor(hintColor)
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        }
    )
}

// Higher speed or lower friction means a longer glide after the finger lifts.
private const val FLING_SPEED = 1.4f
private const val FLING_FRICTION = 0.7f

/** An EditText that keeps gliding after a swipe. */
private class FlingEditText(context: Context) : EditText(context) {
    private val scroller = OverScroller(context).apply { setFriction(ViewConfiguration.getScrollFriction() * FLING_FRICTION) }
    private var tracker: VelocityTracker? = null

    private fun maxScroll(): Int =
        ((layout?.height ?: 0) - (height - totalPaddingTop - totalPaddingBottom)).coerceAtLeast(0)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            scroller.forceFinished(true)
            tracker?.recycle()
            tracker = VelocityTracker.obtain()
        }
        tracker?.addMovement(event)
        // Keep the sheet and lists around the field from taking the swipe.
        if (maxScroll() > 0) parent?.requestDisallowInterceptTouchEvent(true)
        val handled = super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && !hasSelection() && maxScroll() > 0) {
            tracker?.computeCurrentVelocity(1000)
            val speed = tracker?.yVelocity ?: 0f
            if (kotlin.math.abs(speed) > ViewConfiguration.get(context).scaledMinimumFlingVelocity) {
                scroller.fling(0, scrollY, 0, (-speed * FLING_SPEED).toInt(), 0, 0, 0, maxScroll())
                postInvalidateOnAnimation()
            }
        }
        return handled
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scrollX, scroller.currY)
            postInvalidateOnAnimation()
        }
    }
}
