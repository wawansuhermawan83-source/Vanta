package dev.vanta.tuner.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.vanta.tuner.Tab
import dev.vanta.tuner.core.ShellMode

/** The single shared corner radius. Small enough to keep the instrument-panel feel. */
val VantaShape = RoundedCornerShape(6.dp)

@Composable
fun Mono(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 10.sp,
    color: Color = LocalV.current.dim,
    weight: FontWeight = FontWeight.Normal,
    tracking: TextUnit = 1.sp,
    maxLines: Int = 1,
    lineHeight: TextUnit = size * 1.45f
) {
    val scale = LocalUiScale.current
    Text(
        text = text,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = size * scale.text,
            fontWeight = weight,
            letterSpacing = tracking,
            lineHeight = lineHeight * scale.text
        )
    )
}

@Composable
fun Hairline(modifier: Modifier = Modifier, strong: Boolean = false) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(if (strong) LocalV.current.lineStrong else LocalV.current.line)
    )
}

@Composable
fun SectionHeader(index: String, title: String, trailing: String? = null) {
    val c = LocalV.current
    Row(
        Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Mono(index, color = c.faint, size = 9.sp)
        Spacer(Modifier.width(10.dp))
        Mono(title, color = c.dim, size = 9.sp, weight = FontWeight.Medium, tracking = 1.6.sp)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(c.line))
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            Mono(trailing, color = c.faint, size = 9.sp)
        }
    }
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val c = LocalV.current
    Column(
        modifier
            .fillMaxWidth()
            .background(c.panel, VantaShape)
            .border(1.dp, if (selected) c.fg else c.line, VantaShape)
            .padding(14.dp)
            .animateContentSize(),
        content = content
    )
}

@Composable
fun VantaButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val c = LocalV.current
    val bg = when {
        !enabled -> c.panel
        filled -> c.inverse
        else -> Color.Transparent
    }
    val fg = when {
        !enabled -> c.faint
        filled -> c.inverseFg
        else -> c.fg
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f)
    )
    Box(
        modifier
            .height(if (compact) 34.dp else 44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(bg, VantaShape)
            .border(1.dp, if (enabled) (if (filled) c.inverse else c.lineStrong) else c.line, VantaShape)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Mono(label, color = fg, size = if (compact) 9.sp else 10.sp, weight = FontWeight.Medium, tracking = 1.3.sp)
    }
}

@Composable
fun VantaChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalV.current
    Box(
        modifier
            .height(30.dp)
            .background(if (selected) c.fg else Color.Transparent, VantaShape)
            .border(1.dp, if (selected) c.fg else c.line, VantaShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Mono(
            label,
            color = if (selected) c.inverseFg else c.dim,
            size = 9.sp,
            weight = if (selected) FontWeight.Medium else FontWeight.Normal,
            tracking = 1.sp
        )
    }
}

@Composable
fun VantaToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalV.current
    Box(
        Modifier
            .size(width = 40.dp, height = 22.dp)
            .border(1.dp, if (checked) c.fg else c.lineStrong, VantaShape)
            .clickable { onChange(!checked) }
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .size(width = 14.dp, height = 14.dp)
                .background(if (checked) c.fg else Color.Transparent, VantaShape)
                .border(1.dp, if (checked) c.fg else c.lineStrong, VantaShape)
        )
    }
}

@Composable
fun RiskBars(risk: Int, modifier: Modifier = Modifier) {
    val c = LocalV.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(3) { i ->
            Box(
                Modifier
                    .size(width = 3.dp, height = (6 + i * 2).dp)
                    .background(if (i < risk) c.fg else c.line)
            )
        }
    }
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, color: Color = LocalV.current.fg) {
    val c = LocalV.current
    Box(modifier.fillMaxWidth().height(2.dp).background(c.line)) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color)
        )
    }
}

@Composable
fun StatCell(label: String, value: String, unit: String, note: String, modifier: Modifier = Modifier) {
    val c = LocalV.current
    Column(modifier.padding(vertical = 12.dp)) {
        Mono(label, color = c.faint, size = 8.sp, tracking = 1.4.sp)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                color = c.fg,
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Light,
                    fontSize = 28.sp,
                    letterSpacing = (-0.8).sp
                )
            )
            if (unit.isNotBlank()) {
                Spacer(Modifier.width(3.dp))
                Mono(unit, color = c.dim, size = 9.sp, modifier = Modifier.padding(bottom = 5.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Mono(note, color = c.faint, size = 8.sp, tracking = 0.4.sp)
    }
}

@Composable
fun KV(k: String, v: String, vColor: Color = LocalV.current.fg) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Mono(k, color = LocalV.current.faint, size = 9.sp, modifier = Modifier.width(112.dp), maxLines = 2)
        Mono(v, color = vColor, size = 10.sp, modifier = Modifier.weight(1f), maxLines = 4, lineHeight = 15.sp)
    }
}

@Composable
fun ScreenHeader(index: String, title: String, subtitle: String, right: @Composable (() -> Unit)? = null) {
    val c = LocalV.current
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mono(index, color = c.faint, size = 9.sp)
            Spacer(Modifier.width(10.dp))
            Mono(title, color = c.fg, size = 9.sp, weight = FontWeight.Medium, tracking = 1.8.sp)
            Spacer(Modifier.weight(1f))
            right?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            color = c.fg,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 22.sp * LocalUiScale.current.text,
                letterSpacing = (-0.5).sp,
                lineHeight = 27.sp * LocalUiScale.current.text
            )
        )
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
    val c = LocalV.current
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, tint = c.faint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Mono(placeholder, color = c.faint, size = 10.sp)
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = c.fg,
                        letterSpacing = 0.4.sp
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(c.fg),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                Mono("CLEAR", color = c.dim, size = 8.sp, modifier = Modifier.clickable { onChange("") })
            }
        }
        Hairline()
    }
}

@Composable
fun TopBar(status: String, online: Boolean, onStatus: () -> Unit, onSettings: () -> Unit) {
    val c = LocalV.current
    Column(Modifier.statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                VantaMark(Modifier.size(22.dp), c.fg)
                Spacer(Modifier.width(9.dp))
                Text(
                    "VANTA",
                    color = c.fg,
                    style = TextStyle(
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        letterSpacing = 4.5.sp
                    )
                )
                Spacer(Modifier.width(9.dp))
                Mono("SYS", color = c.faint, size = 8.sp, tracking = 1.6.sp)
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clickable(onClick = onStatus).padding(vertical = 8.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (online) "●" else "○", color = if (online) c.fg else c.faint, fontSize = 8.sp)
                Spacer(Modifier.width(6.dp))
                Mono(status, color = if (online) c.fg else c.faint, size = 8.sp, tracking = 1.1.sp)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(32.dp).border(1.dp, c.line, VantaShape).clickable(onClick = onSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Settings, "Settings", tint = c.fg, modifier = Modifier.size(15.dp))
            }
        }
        Hairline()
    }
}

@Composable
fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val c = LocalV.current
    Column(Modifier.navigationBarsPadding()) {
        Hairline()
        Row(Modifier.fillMaxWidth().height(58.dp)) {
            Tab.entries.forEach { tab ->
                val on = tab == selected
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .background(if (on) c.fg else Color.Transparent)
                    )
                    Spacer(Modifier.height(7.dp))
                    Mono(tab.index, color = if (on) c.faint else c.faint.copy(alpha = 0.7f), size = 7.sp * LocalUiScale.current.text, tracking = 1.sp)
                    Spacer(Modifier.height(2.dp))
                    Mono(
                        tab.label,
                        color = if (on) c.fg else c.dim,
                        size = 8.sp * LocalUiScale.current.text,
                        weight = if (on) FontWeight.Medium else FontWeight.Normal,
                        tracking = 0.9.sp
                    )
                }
            }
        }
    }
}

@Composable
fun IconSquare(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = LocalV.current
    Box(
        Modifier.size(34.dp).border(1.dp, c.line, VantaShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = c.fg, modifier = Modifier.size(15.dp))
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 34.dp) {
    val c = LocalV.current
    val pm = LocalContext.current.packageManager
    val bmp = remember(pkg) {
        runCatching { pm.getApplicationIcon(pkg).toBitmap(72, 72).asImageBitmap() }.getOrNull()
    }
    Box(
        Modifier.size(size).border(1.dp, c.line, VantaShape).clip(RoundedCornerShape(2.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(bmp, null, modifier = Modifier.size(size - 2.dp))
        } else {
            Mono(pkg.take(2).uppercase(), color = c.dim, size = 9.sp)
        }
    }
}

@Composable
fun EmptyState(title: String, body: String) {
    val c = LocalV.current
    Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        WaveGlyph(
            seed = title.hashCode(),
            modifier = Modifier.size(width = 58.dp, height = 24.dp),
            tint = c.faint
        )
        Spacer(Modifier.height(12.dp))
        Mono(title, color = c.fg, size = 10.sp, weight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(body, color = c.dim, style = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp))
    }
}

@Composable
fun StatusPill(text: String, on: Boolean) {
    val c = LocalV.current
    Row(
        Modifier.border(1.dp, if (on) c.fg else c.line, VantaShape).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(4.dp).background(if (on) c.fg else c.faint))
        Spacer(Modifier.width(5.dp))
        Mono(text, color = if (on) c.fg else c.faint, size = 7.sp, tracking = 1.sp)
    }
}
