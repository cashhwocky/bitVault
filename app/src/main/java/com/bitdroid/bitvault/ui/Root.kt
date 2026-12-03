package com.bitdroid.bitvault.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bitdroid.bitvault.MainActivity
import com.bitdroid.bitvault.Screen

@Composable
fun VaultRoot(a: MainActivity) {
    val t = tones()
    val ctx = LocalContext.current
    val scheme = remember(t.dark) { if (t.dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx) }
    MaterialTheme(colorScheme = scheme) {
        Box(Modifier.fillMaxSize().background(t.bg)) {
            AnimatedContent(
                a.screen,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
                },
                label = "screen",
            ) { s ->
                when (s) {
                    Screen.SETUP -> SetupScreen(a)
                    Screen.LOCKED -> LockScreen(a)
                    Screen.HOME -> HomeScreen(a)
                    Screen.PICKER -> PickerScreen(a)
                    Screen.VIEWER -> ViewerScreen(a)
                }
            }
            BusyOverlay(a)
        }

        if (a.pendingFileDelete.isNotEmpty()) {
            val n = a.pendingFileDelete.size
            ConfirmDialog(
                "Delete the original file${if (n == 1) "" else "s"}?",
                "$n file${if (n == 1) " is" else "s are"} safely locked in bitVault. Delete the unencrypted original${if (n == 1) "" else "s"} from where you picked ${if (n == 1) "it" else "them"}?",
                "Delete", danger = true,
                onYes = { a.deleteDocs(a.pendingFileDelete) },
                onNo = { a.pendingFileDelete = emptyList() },
            )
        }

        a.update?.let { (ver, url) ->
            ConfirmDialog(
                "bitVault $ver is out", "You have ${com.bitdroid.bitvault.BuildConfig.VERSION_NAME}. Your locked items stay put when you update.",
                "Download", onYes = { a.update = null; a.openUrl(url) }, onNo = { a.update = null },
            )
        }
    }
}

@Composable
private fun BusyOverlay(a: MainActivity) {
    val b = a.busy
    AnimatedVisibility(b != null, enter = fadeIn(), exit = fadeOut()) {
        val t = tones()
        val shown = b ?: return@AnimatedVisibility
        val spin by rememberInfiniteTransition(label = "busy").animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "s")
        val f by animateFloatAsState(shown.fraction, label = "f")
        Box(
            Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(remember { MutableInteractionSource() }, null) {},
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.padding(32.dp).widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(t.card).padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().rotate(spin).clip(CookieShape(9, 0.08f)).background(t.pill))
                    Glyph(G.LOCK, t.onPill, 36.dp)
                }
                Spacer(Modifier.height(18.dp))
                Text("${shown.title} ${shown.done.coerceAtLeast(1)} of ${shown.total}", color = t.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(t.card2)) {
                    Box(Modifier.fillMaxWidth(f.coerceIn(0.02f, 1f)).height(12.dp).clip(RoundedCornerShape(6.dp)).background(t.pill))
                }
                Spacer(Modifier.height(10.dp))
                Text("Keep bitVault open", color = t.sub, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun ConfirmDialog(title: String, body: String, yes: String, danger: Boolean = false, onYes: () -> Unit, onNo: () -> Unit) {
    val t = tones()
    Dialog(onDismissRequest = onNo) {
        Column(Modifier.clip(RoundedCornerShape(32.dp)).background(t.card).padding(24.dp)) {
            Text(title, color = t.text, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(10.dp))
            Text(body, color = t.sub, fontSize = 15.sp, lineHeight = 21.sp)
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(t.card2).squish(onClick = onNo),
                    contentAlignment = Alignment.Center,
                ) { Text("Cancel", color = t.text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                Box(
                    Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(26.dp)).background(if (danger) t.danger else t.pill).squish(onClick = onYes),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(yes, color = if (danger) (if (t.dark) Color(0xFF690005) else Color.White) else t.onPill, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
