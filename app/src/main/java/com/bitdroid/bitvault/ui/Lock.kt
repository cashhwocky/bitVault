package com.bitdroid.bitvault.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bitdroid.bitvault.Bio
import com.bitdroid.bitvault.LockType
import com.bitdroid.bitvault.MainActivity
import com.bitdroid.bitvault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Big slowly-turning cookie with a glyph in the middle. */
@Composable
fun SpinCookie(glyph: G, size: Int = 128) {
    val t = tones()
    val spin by rememberInfiniteTransition(label = "spin")
        .animateFloat(0f, 360f, infiniteRepeatable(tween(26000, easing = LinearEasing)), label = "r")
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().rotate(spin).clip(CookieShape(9, 0.07f)).background(t.pill))
        Glyph(glyph, t.onPill, (size * 0.42f).dp)
    }
}

/** Shake left-right when [key] changes (wrong PIN). */
@Composable
fun rememberShake(key: Int): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == 0) return@LaunchedEffect
        for (x in listOf(-18f, 16f, -12f, 9f, -5f, 0f)) a.animateTo(x, tween(45))
    }
    return a.value
}

// --------------------------------------------------------------------------------- PIN pad

@Composable
fun PinPad(
    length: Int,
    maxLen: Int,
    onDigit: (Int) -> Unit,
    onBack: () -> Unit,
    leftGlyph: G?,
    onLeft: () -> Unit,
    enabled: Boolean = true,
) {
    val t = tones()
    val view = LocalView.current
    val rows = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(-1, 0, -2))
    Column(Modifier.widthIn(max = 340.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { k ->
                    Box(Modifier.weight(1f).aspectRatio(1.45f), contentAlignment = Alignment.Center) {
                        when {
                            k >= 0 -> Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(t.card)
                                    .squish(enabled = enabled && length < maxLen) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onDigit(k)
                                    },
                                contentAlignment = Alignment.Center,
                            ) { Text("$k", color = t.text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold) }
                            k == -1 && leftGlyph != null -> Box(
                                Modifier.size(64.dp).clip(CookieShape(6, 0.1f)).background(t.pill).squish(enabled = enabled, onClick = onLeft),
                                contentAlignment = Alignment.Center,
                            ) { Glyph(leftGlyph, t.onPill, 28.dp) }
                            k == -2 -> Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).squish(enabled = enabled && length > 0) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onBack()
                                },
                                contentAlignment = Alignment.Center,
                            ) { Glyph(G.BACKSPACE, t.text, 30.dp) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PinDots(count: Int, filled: Int, shake: Float) {
    val t = tones()
    Row(Modifier.offset { IntOffset(shake.roundToInt(), 0) }.height(26.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until count) {
            val on = i < filled
            val s by animateFloatAsState(if (on) 1f else 0.55f, spring(0.4f, 700f), label = "dot")
            Box(
                Modifier.size(20.dp).graphicsLayer { scaleX = s; scaleY = s }
                    .clip(if (on) CookieShape(6, 0.12f) else CircleShape)
                    .background(if (on) t.pill else t.card2),
            )
        }
    }
}

// --------------------------------------------------------------------------------- password field

@Composable
fun PasswordBox(value: String, onChange: (String) -> Unit, hint: String, onDone: () -> Unit, shake: Float) {
    val t = tones()
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(hint, color = t.sub) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        shape = RoundedCornerShape(26.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = t.card, unfocusedContainerColor = t.card,
            focusedBorderColor = t.pill, unfocusedBorderColor = Color.Transparent,
            focusedTextColor = t.text, unfocusedTextColor = t.text, cursorColor = t.pill,
        ),
        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().offset { IntOffset(shake.roundToInt(), 0) },
    )
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, filled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = tones()
    Box(
        modifier.widthIn(max = 380.dp).fillMaxWidth().height(58.dp).clip(RoundedCornerShape(29.dp))
            .background(if (!filled) t.card else if (enabled) t.pill else t.card2)
            .squish(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (!filled) t.text else if (enabled) t.onPill else t.sub, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

// --------------------------------------------------------------------------------- setup

private enum class Step { INTRO, TYPE, ENTER, CONFIRM, BIO }

@Composable
fun SetupScreen(a: MainActivity, changing: Boolean = false, onDone: () -> Unit = {}) {
    val t = tones()
    var step by remember { mutableStateOf(if (changing) Step.TYPE else Step.INTRO) }
    var type by remember { mutableStateOf(LockType.PIN) }
    var first by remember { mutableStateOf("") }
    var entry by remember { mutableStateOf("") }
    var shakeKey by remember { mutableIntStateOf(0) }
    var working by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val shake = rememberShake(shakeKey)

    fun finish(secret: String) {
        working = true
        scope.launch {
            withContext(Dispatchers.Default) {
                if (changing) Vault.changeSecret(a, secret, type) else Vault.setUp(a, secret, type)
            }
            working = false
            if (changing) { a.toast("Unlock changed"); onDone() }
            else if (Bio.available(a)) step = Step.BIO
            else { a.afterUnlock() }
        }
    }

    fun submit() {
        when (step) {
            Step.ENTER -> {
                val min = if (type == LockType.PIN) 4 else 6
                if (entry.length < min) { err = if (type == LockType.PIN) "Use at least 4 digits" else "Use at least 6 characters"; shakeKey++; return }
                first = entry; entry = ""; err = null; step = Step.CONFIRM
            }
            Step.CONFIRM -> {
                if (entry != first) { err = "That didn't match. Try again."; shakeKey++; entry = ""; first = ""; step = Step.ENTER; return }
                finish(entry)
            }
            else -> {}
        }
    }

    Column(
        Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            step,
            transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) },
            label = "setup",
            modifier = Modifier.weight(1f),
        ) { s ->
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                when (s) {
                    Step.INTRO -> {
                        Spacer(Modifier.weight(1f))
                        SpinCookie(G.LOCK, 150)
                        Spacer(Modifier.height(28.dp))
                        Text("bitVault", color = t.text, fontSize = 40.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Lock photos, videos and files behind your fingerprint, face, PIN or password. " +
                                "They're encrypted on your phone and removed from your gallery.",
                            color = t.sub, fontSize = 16.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
                        )
                        Spacer(Modifier.height(18.dp))
                        Box(Modifier.clip(RoundedCornerShape(22.dp)).background(t.tonal).padding(16.dp)) {
                            Text(
                                "Heads up: everything lives only inside bitVault. Uninstalling it, clearing its data or " +
                                    "forgetting your PIN/password erases it all. Restore things to your gallery first.",
                                color = t.onTonal, fontSize = 14.sp, lineHeight = 19.sp,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        BigButton("Get started") { step = Step.TYPE }
                    }
                    Step.TYPE -> {
                        Spacer(Modifier.weight(1f))
                        SpinCookie(G.SHIELD, 110)
                        Spacer(Modifier.height(24.dp))
                        Text(if (changing) "New unlock" else "How do you unlock?", color = t.text, fontSize = 30.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(8.dp))
                        Text("This is always your backup, even with fingerprint or face on.", color = t.sub, fontSize = 15.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(26.dp))
                        ChoiceCard("PIN", "Numbers, 4 or more", type == LockType.PIN) { type = LockType.PIN }
                        Spacer(Modifier.height(12.dp))
                        ChoiceCard("Password", "Letters and numbers, 6 or more", type == LockType.PASSWORD) { type = LockType.PASSWORD }
                        Spacer(Modifier.weight(1f))
                        BigButton("Next") { entry = ""; err = null; step = Step.ENTER }
                    }
                    Step.ENTER, Step.CONFIRM -> {
                        Spacer(Modifier.height(30.dp))
                        Text(if (s == Step.ENTER) "Choose a ${type.label()}" else "Enter it again", color = t.text, fontSize = 28.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(8.dp))
                        Text(err ?: if (type == LockType.PIN) "6+ digits is a lot harder to guess" else "Longer is stronger", color = if (err != null) t.danger else t.sub, fontSize = 15.sp)
                        Spacer(Modifier.height(28.dp))
                        if (type == LockType.PIN) {
                            PinDots(maxOf(entry.length, if (s == Step.CONFIRM) first.length else 4).coerceAtMost(12), entry.length, shake)
                            Spacer(Modifier.weight(1f))
                            PinPad(
                                entry.length, 12,
                                onDigit = { entry += it; if (s == Step.CONFIRM && entry.length == first.length) submit() },
                                onBack = { entry = entry.dropLast(1) },
                                leftGlyph = if (s == Step.ENTER && entry.length >= 4) G.CHECK else null,
                                onLeft = { submit() },
                                enabled = !working,
                            )
                        } else {
                            PasswordBox(entry, { entry = it }, if (s == Step.ENTER) "Password" else "Same password", { submit() }, shake)
                            Spacer(Modifier.weight(1f))
                            BigButton(if (s == Step.ENTER) "Next" else "Done", enabled = !working && entry.isNotEmpty()) { submit() }
                        }
                        if (working) { Spacer(Modifier.height(10.dp)); Text("Setting up encryption…", color = t.sub, fontSize = 14.sp) }
                    }
                    Step.BIO -> {
                        Spacer(Modifier.weight(1f))
                        SpinCookie(G.FINGER, 150)
                        Spacer(Modifier.height(28.dp))
                        Text("Use fingerprint or face?", color = t.text, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Unlock with whatever your phone has set up. If you add a new fingerprint or face later, " +
                                "bitVault asks for your ${type.label()} once and you can turn this back on.",
                            color = t.sub, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 21.sp,
                        )
                        Spacer(Modifier.weight(1f))
                        BigButton("Turn on") {
                            enableBio(a) { a.afterUnlock() }
                        }
                        Spacer(Modifier.height(10.dp))
                        BigButton("Not now", filled = false) { a.afterUnlock() }
                    }
                }
            }
        }
    }
}

private fun LockType.label() = if (this == LockType.PIN) "PIN" else "password"

fun enableBio(a: MainActivity, then: () -> Unit) {
    Bio.prompt(a, encrypt = true, iv = null, title = "Turn on biometric unlock", subtitle = "Touch the sensor or look at your phone", negative = "Cancel") { r ->
        when (r) {
            is Bio.Result.Ok -> { Vault.enableBio(a, r.cipher); a.bioOn = true; a.toast("Fingerprint / face unlock is on") }
            is Bio.Result.Error -> a.toast("Couldn't turn it on: ${r.msg}")
            else -> {}
        }
        then()
    }
}

@Composable
private fun ChoiceCard(title: String, sub: String, on: Boolean, onClick: () -> Unit) {
    val t = tones()
    Row(
        Modifier.widthIn(max = 380.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(if (on) t.pill else t.card)
            .squish(onClick = onClick).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (on) t.onPill else t.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = if (on) t.onPill.copy(alpha = 0.8f) else t.sub, fontSize = 14.sp)
        }
        Box(Modifier.size(30.dp).clip(CookieShape(6, 0.12f)).background(if (on) t.onPill else t.card2), contentAlignment = Alignment.Center) {
            if (on) Glyph(G.CHECK, t.pill, 20.dp)
        }
    }
}

// --------------------------------------------------------------------------------- lock screen

@Composable
fun LockScreen(a: MainActivity) {
    val t = tones()
    val type = remember { Vault.lockType(a) }
    val pinLen = remember { Vault.pinLength(a) }
    var entry by remember { mutableStateOf("") }
    var shakeKey by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()
    val shake = rememberShake(shakeKey)
    val lockedUntil = Vault.lockedUntil(a)
    val waiting = lockedUntil > now

    LaunchedEffect(waiting) {
        while (Vault.lockedUntil(a) > System.currentTimeMillis()) { now = System.currentTimeMillis(); delay(500) }
        now = System.currentTimeMillis()
    }

    fun tryBio() {
        if (!a.bioOn) return
        Bio.prompt(a, encrypt = false, iv = Vault.bioIv(a), title = "Unlock bitVault", subtitle = "", negative = "Use ${type.label()}") { r ->
            when (r) {
                is Bio.Result.Ok -> if (Vault.unlockWithBio(a, r.cipher)) a.afterUnlock() else msg = "Biometric unlock failed, use your ${type.label()}"
                is Bio.Result.Invalidated -> {
                    Vault.disableBio(a); a.bioOn = false
                    msg = "Fingerprints or face changed. Enter your ${type.label()}, then turn biometrics back on in Settings."
                }
                is Bio.Result.Error -> msg = r.msg
                else -> {}
            }
        }
    }

    fun check(secret: String) {
        if (checking || waiting) return
        checking = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) { Vault.unlockWithSecret(a, secret) }
            checking = false
            if (ok) a.afterUnlock() else {
                Vault.recordFail(a)
                now = System.currentTimeMillis()
                shakeKey++; entry = ""
                val n = Vault.failCount(a)
                msg = if (n >= 5) "Too many tries" else "Wrong ${type.label()}"
            }
        }
    }

    LaunchedEffect(Unit) { if (a.bioOn) tryBio() }

    Column(
        Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        SpinCookie(G.LOCK, 112)
        Spacer(Modifier.height(20.dp))
        Text("bitVault", color = t.text, fontSize = 32.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(6.dp))
        val line = when {
            waiting -> "Try again in ${((lockedUntil - now) / 1000) + 1}s"
            checking -> "Unlocking…"
            else -> msg ?: "Enter your ${type.label()}"
        }
        Text(line, color = if (msg != null && !checking) t.danger else t.sub, fontSize = 15.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        if (type == LockType.PIN) {
            PinDots(pinLen.coerceIn(4, 12), entry.length, shake)
            Spacer(Modifier.weight(1f))
            PinPad(
                entry.length, pinLen,
                onDigit = { entry += it; msg = null; if (entry.length == pinLen) check(entry) },
                onBack = { entry = entry.dropLast(1) },
                leftGlyph = if (a.bioOn) G.FINGER else null,
                onLeft = { tryBio() },
                enabled = !checking && !waiting,
            )
        } else {
            PasswordBox(entry, { entry = it; msg = null }, "Password", { check(entry) }, shake)
            Spacer(Modifier.weight(1f))
            if (a.bioOn) {
                Box(Modifier.size(72.dp).clip(CookieShape(6, 0.1f)).background(t.pill).squish { tryBio() }, contentAlignment = Alignment.Center) {
                    Glyph(G.FINGER, t.onPill, 32.dp)
                }
                Spacer(Modifier.height(16.dp))
            }
            BigButton("Unlock", enabled = entry.isNotEmpty() && !checking && !waiting) { check(entry) }
        }
        Spacer(Modifier.height(8.dp))
    }
}
