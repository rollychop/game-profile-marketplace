package com.rollychop.profiles.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.rollychop.profiles.*
import com.rollychop.profiles.data.*
import com.rollychop.profiles.model.*
import com.rollychop.profiles.ui.kit.*
import com.rollychop.profiles.ui.kit.Icon
import com.rollychop.profiles.ui.kit.Text
import com.rollychop.profiles.util.*
import kotlinx.coroutines.*

@Composable
fun SignInScreen(g: AppGraph, next: Route?) {
    var who by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var sentTo by rememberSaveable { mutableStateOf<String?>(null) }
    var hint by rememberSaveable { mutableStateOf<String?>(null) }
    var resendAt by rememberSaveable { mutableStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val time by ticker(1000)

    fun run(block: suspend () -> Unit) { if (busy) return; busy = true; error = null; scope.launch { try { block() } catch (e: ApiException) { error = e.message } finally { busy = false } } }
    fun send() = run { val s = g.api.requestCode(who); sentTo = s.identifier; hint = s.devCode; code = ""; resendAt = now() + s.resendIn * 1000L }
    fun verify() = run { g.signedIn(g.api.verify(sentTo!!, code)); if (next != null) g.replace(next) else g.back() }

    Column(Modifier.fillMaxSize().background(Ink.bg).imePadding().navigationBarsPadding()) {
        TopBar("Sign in", onBack = { if (sentTo != null) { sentTo = null; error = null } else g.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Gutter), Arrangement.spacedBy(16.dp)) {
            if (sentTo == null) {
                Text("Your order and login details reach only you. We send a one-time code, so there is no password to remember.", color = Ink.muted)
                Field(who, { who = it; error = null }, "Email or mobile number", focus = true, hint = "98765 43210", error = error, options = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Go), onDone = ::send)
                Btn("Send code", Modifier.fillMaxWidth(), enabled = who.isNotBlank(), busy = busy, onClick = ::send)
            } else {
                Text("Enter the 6-digit code we sent to $sentTo.", color = Ink.muted)
                Field(code, { v -> code = v.filter(Char::isDigit).take(6); error = null; if (code.length == 6) verify() }, "Code", focus = true, big = true, error = error, options = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done))
                hint?.let { Text("Test build: the code is $it", type.small, Ink.pending) }
                Btn("Continue", Modifier.fillMaxWidth(), enabled = code.length == 6, busy = busy, onClick = ::verify)
                val left = ((resendAt - time) / 1000).toInt()
                Btn(if (left > 0) "Send again in $left s" else "Send a new code", Modifier.fillMaxWidth(), Look.Quiet, enabled = left <= 0 && !busy, onClick = ::send)
            }
        }
    }
}

/** The current time, updated while the screen is visible. */
@Composable
fun ticker(every: Long): State<Long> = produceState(now()) { while (true) { delay(every); value = now() } }
