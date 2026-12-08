package com.habitmaker.app

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.widget.ImageView
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat

private val DarkBackground = Color(0xFF090A0B)
private val LightBackground = Color(0xFFF5F0E8)

@Composable
internal fun LoadingScreen(
    label: String,
    darkTheme: Boolean = isSystemInDarkTheme(),
    action: (@Composable () -> Unit)? = null
) {
    val animate = ValueAnimator.areAnimatorsEnabled()
    val themeProgress by animateFloatAsState(
        targetValue = if (darkTheme) 1f else 0f,
        animationSpec = tween(if (animate) 240 else 0),
        label = "Loader theme"
    )
    val background = lerp(LightBackground, DarkBackground, themeProgress)
    val compositor = remember {
        if (Build.VERSION.SDK_INT >= 33) InkCompositor() else null
    }
    val ink = lerp(Color.Black, Color.White, themeProgress)
    val controller = LocalActivity.current?.window?.let { window ->
        remember(window) { WindowCompat.getInsetsController(window, window.decorView) }
    }
    DisposableEffect(controller) {
        val status = controller?.isAppearanceLightStatusBars
        val navigation = controller?.isAppearanceLightNavigationBars
        onDispose {
            if (controller != null && status != null && navigation != null) {
                controller.isAppearanceLightStatusBars = status
                controller.isAppearanceLightNavigationBars = navigation
            }
        }
    }
    SideEffect {
        controller?.isAppearanceLightStatusBars = themeProgress < 0.5f
        controller?.isAppearanceLightNavigationBars = themeProgress < 0.5f
    }

    CompositionLocalProvider(LocalContentColor provides ink) {
        Box(Modifier.fillMaxSize().ambientGradient(darkTheme, background).systemBarsPadding()) {
            Column(
                Modifier.align(Alignment.Center).widthIn(max = 660.dp).fillMaxWidth()
                    .semantics {
                        contentDescription = label
                        liveRegion = LiveRegionMode.Polite
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AndroidView(
                    factory = { context ->
                        ImageView(context).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                val source = ImageDecoder.createSource(resources, R.raw.boulder_loader)
                                setImageDrawable(ImageDecoder.decodeDrawable(source).also { frame ->
                                    (frame as? AnimatedImageDrawable)?.repeatCount =
                                        AnimatedImageDrawable.REPEAT_INFINITE
                                })
                            } else {
                                resources.openRawResource(R.raw.boulder_loader).use { source ->
                                    Movie.decodeStream(source)?.let { setImageDrawable(LegacyGif(it)) }
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().aspectRatio(454f / 256),
                    update = { view ->
                        if (Build.VERSION.SDK_INT >= 33 && compositor != null) {
                            compositor.applyTo(view, ink)
                        } else {
                            view.colorFilter = inkFilter(ink, background)
                        }
                        (view.drawable as? Animatable)?.let { gif ->
                            if (animate && !gif.isRunning) gif.start()
                            if (!animate) gif.stop()
                        }
                    },
                    onRelease = { view -> (view.drawable as? Animatable)?.stop() }
                )
            }
            if (action != null) Box(Modifier.align(Alignment.TopStart).padding(12.dp)) { action() }
        }
    }
}

@RequiresApi(33)
private class InkCompositor {
    private val shader = RuntimeShader(
        """
        uniform shader frame;
        layout(color) uniform half4 ink;
        half4 main(float2 position) {
            half4 pixel = frame.eval(position);
            if (pixel.a == 0.0) return half4(0.0);
            half luminance = dot(pixel.rgb / pixel.a, half3(0.2126, 0.7152, 0.0722));
            half opacity = clamp((0.961 - luminance) * 1.16, 0.0, 1.0) * pixel.a;
            return half4(ink.rgb * opacity, opacity);
        }
        """.trimIndent()
    )

    fun applyTo(view: ImageView, ink: Color) {
        shader.setColorUniform("ink", android.graphics.Color.valueOf(ink.red, ink.green, ink.blue))
        // A fresh effect snapshots the updated uniform while the drawable continues playing.
        view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "frame"))
    }
}

private fun inkFilter(ink: Color, background: Color): ColorMatrixColorFilter {
    // Older Android versions composite the same ink directly onto the current background.
    fun channel(foreground: Float, paper: Float): FloatArray {
        val range = paper - foreground
        return floatArrayOf(0.2126f * range, 0.7152f * range, 0.0722f * range, 0f, foreground * 255f)
    }
    return ColorMatrixColorFilter(
        channel(ink.red, background.red) + channel(ink.green, background.green) +
            channel(ink.blue, background.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
    )
}

@Suppress("DEPRECATION")
private class LegacyGif(private val movie: Movie) : Drawable(), Animatable {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var startedAt: Long? = null
    private val redraw = Runnable { invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val time = startedAt?.let { SystemClock.uptimeMillis() - it } ?: 0L
        movie.setTime((time % movie.duration().coerceAtLeast(1)).toInt())
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width().toFloat() / movie.width(), bounds.height().toFloat() / movie.height())
        movie.draw(canvas, 0f, 0f, paint)
        canvas.restore()
        if (isRunning) scheduleSelf(redraw, SystemClock.uptimeMillis() + 32)
    }

    override fun getIntrinsicWidth() = movie.width()
    override fun getIntrinsicHeight() = movie.height()
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun isRunning() = startedAt != null
    override fun start() { startedAt = SystemClock.uptimeMillis(); invalidateSelf() }
    override fun stop() { startedAt = null; unscheduleSelf(redraw); invalidateSelf() }
}
