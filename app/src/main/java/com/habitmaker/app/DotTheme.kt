package com.habitmaker.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

internal val Signal = Color(0xFFFF4518)
private val OnSignal = Color(0xFF170B06)
internal val PanelShape = RoundedCornerShape(18.dp)
private val ControlShape = RoundedCornerShape(12.dp)

private val Light = lightColorScheme(
    primary = Color(0xFFA52B0E), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD8C8), onPrimaryContainer = Color(0xFF401407),
    secondary = Color(0xFF69554B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2DFD4), onSecondaryContainer = Color(0xFF502719),
    background = Color(0xFFF5F0E8), onBackground = Color(0xFF232220),
    surface = Color(0xFFFCF8F2), onSurface = Color(0xFF232220),
    surfaceVariant = Color(0xFFE9E1D7), onSurfaceVariant = Color(0xFF5D544D),
    surfaceContainer = Color(0xFFF0E9E0), surfaceContainerHigh = Color(0xFFFAF3EB),
    outline = Color(0xFF73665D), outlineVariant = Color(0xFFA6988C)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFF7957), onPrimary = OnSignal,
    primaryContainer = Color(0xFF582213), onPrimaryContainer = Color(0xFFFFDACB),
    secondary = Color(0xFFE1B9AA), onSecondary = Color(0xFF3B2922),
    secondaryContainer = Color(0xFF3B2922), onSecondaryContainer = Color(0xFFFFDACA),
    background = Color(0xFF090A0B), onBackground = Color(0xFFF2F2EF),
    surface = Color(0xFF18191A), onSurface = Color(0xFFF2F2EF),
    surfaceVariant = Color(0xFF292727), onSurfaceVariant = Color(0xFFC0B8B1),
    surfaceContainer = Color(0xFF151617), surfaceContainerHigh = Color(0xFF242323),
    outline = Color(0xFFAAA098), outlineVariant = Color(0xFF746C66)
)

@OptIn(ExperimentalTextApi::class)
private val MatrixFont = FontFamily(
    Font(R.font.doto, FontWeight.Normal, variationSettings = FontVariation.Settings(
        FontVariation.weight(775), FontVariation.Setting("ROND", 100f)
    )),
    Font(R.font.doto, FontWeight.Bold, variationSettings = FontVariation.Settings(
        FontVariation.weight(850), FontVariation.Setting("ROND", 100f)
    ))
)
private val DefaultType = Typography()
private val MatrixTypography = with(DefaultType) {
    Typography(
        displayLarge = displayLarge.copy(fontFamily = MatrixFont),
        displayMedium = displayMedium.copy(fontFamily = MatrixFont),
        displaySmall = displaySmall.copy(fontFamily = MatrixFont),
        headlineLarge = headlineLarge.copy(fontFamily = MatrixFont),
        headlineMedium = headlineMedium.copy(fontFamily = MatrixFont),
        headlineSmall = headlineSmall.copy(fontFamily = MatrixFont),
        titleLarge = titleLarge.copy(fontFamily = MatrixFont),
        titleMedium = titleMedium.copy(fontFamily = MatrixFont),
        titleSmall = titleSmall.copy(fontFamily = MatrixFont),
        bodyLarge = bodyLarge.copy(fontFamily = MatrixFont),
        bodyMedium = bodyMedium.copy(fontFamily = MatrixFont),
        bodySmall = bodySmall.copy(fontFamily = MatrixFont),
        labelLarge = labelLarge.copy(fontFamily = MatrixFont),
        labelMedium = labelMedium.copy(fontFamily = MatrixFont),
        labelSmall = labelSmall.copy(fontFamily = MatrixFont)
    )
}

@Composable
internal fun DotTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = MatrixTypography,
        shapes = Shapes(small = ControlShape, medium = PanelShape, large = PanelShape)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            content()
        }
    }
}

@Composable
internal fun Modifier.ambientGradient(dark: Boolean, background: Color = if (dark) Dark.background else Light.background): Modifier {
    val highlight = if (dark) Color(0xFF432D23) else Color(0xFFFFD5B6)
    val drift = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Ambient light").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(14_000), RepeatMode.Reverse),
            label = "Ambient light intensity"
        )
    } else null
    return this.background(background).drawWithCache {
        val glow = Brush.radialGradient(
            listOf(highlight, highlight.copy(alpha = 0f)),
            center = Offset(0f, 0f), radius = maxOf(size.width, 1f) * 1.25f
        )
        onDrawBehind { drawRect(glow, alpha = 0.28f + 0.27f * (drift?.value ?: 0f)) }
    }
}

internal fun Modifier.dottedOutline(color: Color, shape: Shape = PanelShape, emphasized: Boolean = false): Modifier =
    drawWithCache {
        val width = (if (emphasized) 2.dp else 1.25.dp).toPx()
        val inset = width
        val outline = shape.createOutline(
            Size((size.width - 2 * inset).coerceAtLeast(0f), (size.height - 2 * inset).coerceAtLeast(0f)),
            layoutDirection, this
        )
        val stroke = Stroke(width, cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1.dp.toPx(), 3.dp.toPx())))
        onDrawWithContent {
            drawContent()
            with(drawContext.canvas) {
                save()
                translate(inset, inset)
                drawOutline(outline, color, style = stroke)
                restore()
            }
        }
    }

@Composable
internal fun DotDivider(color: Color = MaterialTheme.colorScheme.outlineVariant) {
    Canvas(Modifier.fillMaxWidth().height(3.dp)) {
        val pitch = 4.dp.toPx()
        for (index in 0..(size.width / pitch).toInt()) {
            drawCircle(color, 0.7.dp.toPx(), Offset(index * pitch, center.y))
        }
    }
}

@Composable
internal fun DotCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val outlined = modifier.dottedOutline(MaterialTheme.colorScheme.outlineVariant)
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    if (onClick == null) {
        Card(modifier = outlined, shape = PanelShape, colors = colors, content = content)
    } else {
        Card(onClick = onClick, modifier = outlined, shape = PanelShape, colors = colors, content = content)
    }
}

@Composable
internal fun DotButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(containerColor = Signal, contentColor = OnSignal),
    content: @Composable RowScope.() -> Unit
) {
    val edge = if (enabled) colors.contentColor.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Button(onClick, modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).dottedOutline(edge, ControlShape),
            enabled, shape = ControlShape, colors = colors, content = content)
    }
}

@Composable
internal fun DotOutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        OutlinedButton(onClick, modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .dottedOutline(MaterialTheme.colorScheme.outline, ControlShape),
            enabled, shape = ControlShape, border = null, content = content)
    }
}

@Composable
internal fun DotTonalButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val edge = MaterialTheme.colorScheme.outlineVariant
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FilledTonalButton(onClick, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .dottedOutline(edge, ControlShape), enabled, shape = ControlShape, content = content)
    }
}

@Composable
internal fun DotChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FilterChip(selected, onClick, label, modifier = Modifier.heightIn(min = 48.dp).dottedOutline(
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, ControlShape
        ), shape = ControlShape, border = null)
    }
}

@Composable
internal fun DotDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    title: @Composable () -> Unit, text: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null
) {
    AlertDialog(onDismissRequest, confirmButton,
        modifier = Modifier.dottedOutline(MaterialTheme.colorScheme.outline, PanelShape),
        dismissButton = dismissButton, title = title, text = text,
        shape = PanelShape, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
}

@Composable
internal fun DotField(
    value: String, onValueChange: (String) -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier, singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceContainer,
        unfocusedContainerColor = colors.surfaceContainer
    )
    BasicTextField(
        value, onValueChange,
        modifier = modifier.semantics(mergeDescendants = true) {}.padding(top = 8.dp)
            .defaultMinSize(minWidth = OutlinedTextFieldDefaults.MinWidth,
                minHeight = OutlinedTextFieldDefaults.MinHeight),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        keyboardOptions = keyboardOptions, singleLine = singleLine,
        visualTransformation = visualTransformation, interactionSource = interaction,
        cursorBrush = SolidColor(colors.primary)
    ) { inner ->
        OutlinedTextFieldDefaults.DecorationBox(
            value, inner, enabled = true, singleLine = singleLine,
            visualTransformation = visualTransformation, interactionSource = interaction,
            label = label, colors = fieldColors,
            container = {
                Box(Modifier.background(colors.surfaceContainer, ControlShape)
                    .dottedOutline(if (focused) colors.primary else colors.outline, ControlShape, focused))
            }
        )
    }
}

@Composable
internal fun DotProgress(progress: () -> Float, modifier: Modifier = Modifier) {
    val value = progress().coerceIn(0f, 1f)
    DotTrack(value, modifier.progressSemantics(value))
}

@Composable
internal fun DotTrack(value: Float, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.height(6.dp)) {
        val pitch = 7.dp.toPx()
        val dots = (size.width / pitch).toInt().coerceAtLeast(1)
        val active = (dots * value).toInt()
        repeat(dots) { index ->
            drawCircle(if (index < active) Signal else track, 1.45.dp.toPx(),
                Offset((index + 0.5f) * size.width / dots, center.y))
        }
    }
}

@Composable
internal fun DotProgress(modifier: Modifier = Modifier) {
    val phase = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Loading dots").animateFloat(
            initialValue = -0.2f, targetValue = 1.2f,
            animationSpec = infiniteRepeatable(tween(1400)),
            label = "Loading position"
        )
    } else null
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.height(6.dp).progressSemantics()) {
        val dots = (size.width / 7.dp.toPx()).toInt().coerceAtLeast(1)
        val position = phase?.value ?: 0.5f
        repeat(dots) { index ->
            val fraction = (index + 0.5f) / dots
            val color = if (kotlin.math.abs(position - fraction) < 0.12f) Signal else track
            drawCircle(color, 1.45.dp.toPx(), Offset(fraction * size.width, center.y))
        }
    }
}

@Composable
internal fun DotNudgeIcon() {
    Canvas(Modifier.size(28.dp, 16.dp)) {
        val pitch = 4.dp.toPx()
        val radius = 1.15.dp.toPx()
        for (column in 0..4) {
            val height = 3 - kotlin.math.abs(2 - column)
            repeat(height) { row ->
                drawCircle(Signal, radius, Offset(center.x + (column - 2) * pitch,
                    center.y + (1 - row) * pitch))
            }
        }
    }
}
