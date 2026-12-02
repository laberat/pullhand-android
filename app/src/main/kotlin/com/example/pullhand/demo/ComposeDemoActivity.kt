package com.example.pullhand.demo

import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.pullhand.PullHandPhase
import com.example.pullhand.PullHandRefresh
import com.example.pullhand.rememberPullHandState
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

class ComposeDemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val index = intent.getIntExtra("paletteIndex", 0)
        setContent { PaletteDemo(index) { finish() } }
    }
}

@Composable
private fun PaletteDemo(initialIndex: Int, back: () -> Unit) {
    val state = rememberPullHandState()
    val palettes = PaletteSheet.PALETTES
    var index by rememberSaveable { mutableIntStateOf(initialIndex) }
    var changed by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    LaunchedEffect(state.phase) {
        if (state.phase == PullHandPhase.Idle && pending) {
            index = (index + 1) % palettes.size
            pending = false
            changed = true
        }
    }
    val current = palettes[index]
    val dark = isSystemInDarkTheme()
    val paper = if (dark) Color(0xff251f1c) else Color(0xfff9f4eb)
    val ink = if (dark) Color(0xfff9eee3) else Color(0xff29201d)
    val muted = if (dark) Color(0xffd0bdb0) else Color(0xff6d584e)
    val accent = if (dark) Color(0xffffbfaa) else Color(0xff923a30)
    val rule = if (dark) Color(0xff53433a) else Color(0xffe1d5c6)
    val status = when (state.phase) {
        PullHandPhase.Pulling -> "继续下拉"
        PullHandPhase.Armed -> "松手换色"
        PullHandPhase.Refreshing -> "正在换色…"
        PullHandPhase.Releasing -> "正在收拢纸页…"
        else -> if (changed) "已换色 · ${current.name}" else "下拉纸页，换一组配色"
    }
    Box(Modifier.fillMaxSize().background(paper).safeDrawingPadding()) {
        PullHandRefresh(onRefresh = { delay(1660); pending = true }, state = state,
            modifier = Modifier.fillMaxSize(), topAnchor = 9.dp) {
            LazyColumn(modifier = Modifier.fillMaxSize().background(paper), overscrollEffect = null,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 23.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label("纸上色谱", 35, ink, Modifier.weight(1f).semantics { heading() }, bold = true)
                        Box(Modifier.clip(RoundedCornerShape(24.dp))
                            .background(if (dark) Color(0xff4a302b) else Color(0xfff1ddd1))
                            .clickable(enabled = state.phase == PullHandPhase.Idle, role = Role.Button) { state.refresh() }
                            .sizeIn(minWidth = 64.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
                            Label("刷新", 14, accent, bold = true)
                        }
                    }
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(status, 14, muted, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
                        Box(Modifier.clickable(role = Role.Button, onClick = back).heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Label(stringResource(R.string.view_demo), 14, accent)
                        }
                    }
                    Spacer(Modifier.height(25.dp))
                    FeaturedPalette(current)
                    Label("色卡收藏", 20, ink, Modifier.padding(top = 27.dp, bottom = 9.dp), bold = true)
                }
                items(palettes.size - 1) { offset ->
                    val palette = palettes[(index + offset + 1) % palettes.size]
                    Spacer(Modifier.fillMaxWidth().height(1.dp).background(rule))
                    Row(Modifier.fillMaxWidth().heightIn(min = 77.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).background(Color(palette.base), RoundedCornerShape(9.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 15.dp)) {
                            Label(palette.name, 17, ink, bold = true)
                            Label(palette.note, 13, muted)
                        }
                        Label(hex(palette.base), 12, muted, mono = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedPalette(palette: PaletteSheet.Palette) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Box(Modifier.fillMaxWidth().heightIn(min = 190.dp).clip(RoundedCornerShape(16.dp))
        .background(Color(palette.base))) {
        Canvas(Modifier.matchParentSize()) {
            PaletteSheet.drawArt(drawContext.canvas.nativeCanvas, size.width.roundToInt(), size.height.roundToInt(),
                palette, paint)
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 19.dp, end = 106.dp, bottom = 20.dp)) {
            val tint = Color(0xfffff5eb)
            Label("当前主色", 13, tint)
            Label(palette.name, 30, tint, Modifier.padding(top = 3.dp), bold = true)
            Label(hex(palette.base), 13, tint, Modifier.padding(top = 8.dp), mono = true)
        }
    }
}

private fun hex(color: Int) = String.format(Locale.ROOT, "#%06X", color and 0xffffff)

@Composable
private fun Label(value: String, size: Int, color: Color, modifier: Modifier = Modifier,
                  bold: Boolean = false, mono: Boolean = false) {
    BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif))
}
