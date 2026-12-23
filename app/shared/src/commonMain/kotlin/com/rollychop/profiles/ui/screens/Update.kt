package com.rollychop.profiles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rollychop.profiles.AppGraph
import com.rollychop.profiles.Route
import com.rollychop.profiles.Tab
import com.rollychop.profiles.data.UpdateStep
import com.rollychop.profiles.data.Updater
import com.rollychop.profiles.model.AppUpdate
import com.rollychop.profiles.ui.kit.*

/** On Home when a newer version is optional. */
@Composable
fun UpdateCard(g: AppGraph, u: AppUpdate, modifier: Modifier = Modifier) = Panel(modifier, gap = room(12)) {
    Mark("Update ready", Icons.star, Ink.accent)
    Text(u.title, type.title)
    Notes(u)
    g.updater?.let { Steps(g, it, u, false) }
}

/** Instead of the tabs when this version is no longer allowed. Orders stay open, because a login may be waiting there. */
@Composable
fun UpdateGate(g: AppGraph, u: AppUpdate) = Column(Modifier.fillMaxSize().background(Ink.bg).statusBarsPadding().navigationBarsPadding()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(room(16))) {
        Spacer(Modifier.height(room(40)))
        Mark("Update needed", Icons.alert, Ink.pending)
        Text("Get the new version to go on", type.hero)
        Text("The version on this phone is too old to work safely.", color = Ink.muted)
        Panel(gap = room(10)) { Text(u.title, type.strong); Notes(u) }
    }
    Column(Modifier.padding(Gutter), Arrangement.spacedBy(8.dp)) {
        g.updater?.let { Steps(g, it, u, true) }
        Btn("Your orders", Modifier.fillMaxWidth(), Look.Quiet) { g.open(Route.TabPage(Tab.Orders)) }
    }
}

private val AppUpdate.title get() = if (name.isBlank()) "A new version" else "Version $name"

@Composable
private fun Notes(u: AppUpdate) = u.notes.lines().filter { it.isNotBlank() }.let { all -> if (all.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { all.forEach { Mark(it.trim(), Icons.check, Ink.text) } } }

@Composable
private fun Steps(g: AppGraph, updater: Updater, u: AppUpdate, required: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val step by updater.step.collectAsState()
    val wide = Modifier.fillMaxWidth()
    // Not on the percentage, which would be read out a hundred times.
    val spoken = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    fun start() = updater.start(u, required)
    val size = if (u.size > 0) " (${(u.size + 524_288) / 1_048_576} MB)" else ""
    when (val s = step) {
        UpdateStep.Idle -> Btn("Update$size", wide, enabled = !g.offline) { start() }
        is UpdateStep.Loading -> { Text(s.part?.let { "Downloading, ${(it * 100).toInt()}%" } ?: "Getting the update", type.strong); Meter(s.part ?: 0f, 1f) }
        UpdateStep.Ready -> { Text("The app closes for a moment while it installs.", type.small, Ink.muted, spoken); Btn("Install now", wide) { updater.install() } }
        UpdateStep.Allow -> { Text("Your phone asks once if this app may install its own updates. Turn it on, then come back.", type.small, Ink.muted, spoken); Btn("Open phone settings", wide) { updater.install() } }
        is UpdateStep.Failed -> { Mark(s.message, Icons.alert, Ink.danger, spoken); Btn("Try again", wide, enabled = !g.offline) { start() } }
    }
    if (!required && step !is UpdateStep.Loading) Btn("Later", wide, Look.Quiet) { g.notNow(u) }
}
