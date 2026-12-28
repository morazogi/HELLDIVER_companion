package com.example.helldivers2wrist_pad

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.helldivers2wrist_pad.advisor.Breakpoints
import com.example.helldivers2wrist_pad.advisor.LoadoutAdvisor
import com.example.helldivers2wrist_pad.advisor.Role
import com.example.helldivers2wrist_pad.advisor.UsageTracker
import com.example.helldivers2wrist_pad.ui.theme.*
import com.example.helldivers2wrist_pad.viewmodel.StratagemViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun AdvisorTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(DarkGray).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Amber, style = Typography.titleLarge)
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
            shape = MaterialTheme.shapes.extraSmall,
        ) { Text("BACK", color = Amber, fontWeight = FontWeight.Bold) }
    }
}

/** Current mission usage + archived sessions. */
@Composable
fun SessionSummaryScreen(viewModel: StratagemViewModel, onBack: () -> Unit) {
    val all by viewModel.allStratagems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val uses by viewModel.sessionUses.collectAsState()
    val history by viewModel.sessionHistory.collectAsState()
    val nameOf = remember(all) { all.associate { it.id to it.name } }
    val unused = UsageTracker.unused(selectedIds, uses)
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        AdvisorTopBar("MISSION DEBRIEF", onBack)
        LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { Text("THIS MISSION", color = Amber, style = Typography.titleMedium) }
            if (uses.isEmpty()) {
                item { Text("No stratagems called in yet.", color = Color.Gray) }
            }
            items(uses.entries.sortedByDescending { it.value }.toList()) { (id, n) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(nameOf[id] ?: id, color = Color.White)
                    Text("x$n", color = MilitaryYellow, fontWeight = FontWeight.Bold)
                }
            }
            if (unused.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("NOT USED YET", color = FailureRed, style = Typography.titleMedium)
                }
                items(unused) { id -> Text(nameOf[id] ?: id, color = Color.Gray) }
            }
            item {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { viewModel.endSession() },
                    colors = ButtonDefaults.buttonColors(containerColor = Amber),
                    shape = MaterialTheme.shapes.extraSmall,
                ) { Text("END MISSION + ARCHIVE", color = NearBlack, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.height(16.dp))
                Text("PAST MISSIONS (${history.size})", color = Amber, style = Typography.titleMedium)
            }
            items(history) { session ->
                Column(
                    Modifier.fillMaxWidth().border(1.dp, Amber.copy(alpha = 0.3f))
                        .background(DarkGray.copy(alpha = 0.3f)).padding(10.dp)
                ) {
                    Text(
                        "${fmt.format(Date(session.startedAtEpochMs))} - ${session.totalUses} calls",
                        color = Amber, fontWeight = FontWeight.Bold,
                    )
                    session.uses.entries.sortedByDescending { it.value }.forEach { (id, n) ->
                        Text("${nameOf[id] ?: id} x$n", color = Color.White, fontSize = 13.sp)
                    }
                    if (session.unusedIds.isNotEmpty()) {
                        Text(
                            "Unused: " + session.unusedIds.joinToString { nameOf[it] ?: it },
                            color = Color.Gray, fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

/** Pick a loadout (defaults to current selection, max 4) + one to try. */
@Composable
fun LoadoutAdvisorScreen(viewModel: StratagemViewModel, onBack: () -> Unit) {
    val roles by viewModel.roles.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    var loadoutIds by remember(roles, selectedIds) {
        mutableStateOf(selectedIds.filter { id -> roles.any { it.id == id } }.take(4).toSet())
    }
    var tryId by remember { mutableStateOf<String?>(null) }
    var pickingTry by remember { mutableStateOf(false) }

    val byId = remember(roles) { roles.associateBy { it.id } }
    val advice = remember(loadoutIds, tryId, roles) {
        val tryOut = tryId?.let { byId[it] }
        if (tryOut == null || loadoutIds.isEmpty()) null
        else LoadoutAdvisor.advise(loadoutIds.mapNotNull { byId[it] }, tryOut, roles)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AdvisorTopBar("LOADOUT ADVISOR", onBack)
        LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(
                    if (pickingTry) "PICK A STRATAGEM TO TRY" else "YOUR LOADOUT (${loadoutIds.size}/4) - TAP TO TOGGLE",
                    color = Amber, style = Typography.titleMedium,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { pickingTry = false },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!pickingTry) Amber else Color.DarkGray),
                        shape = MaterialTheme.shapes.extraSmall,
                    ) { Text("LOADOUT", color = if (!pickingTry) NearBlack else Amber, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { pickingTry = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (pickingTry) Amber else Color.DarkGray),
                        shape = MaterialTheme.shapes.extraSmall,
                    ) { Text("TRY: ${tryId?.let { byId[it]?.name } ?: "PICK"}",
                        color = if (pickingTry) NearBlack else Amber, fontWeight = FontWeight.Bold) }
                }
            }
            items(roles.sortedBy { it.name }) { s ->
                val active = if (pickingTry) tryId == s.id else s.id in loadoutIds
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (active) Amber.copy(alpha = 0.2f) else DarkGray.copy(alpha = 0.3f))
                        .border(1.dp, if (active) Amber else Color.Transparent)
                        .clickable {
                            if (pickingTry) { tryId = s.id; pickingTry = false }
                            else loadoutIds = if (s.id in loadoutIds) loadoutIds - s.id
                                else if (loadoutIds.size < 4) loadoutIds + s.id else loadoutIds
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(s.name, color = Color.White)
                    Text(
                        s.roles.joinToString(" ") { "${it.role.displayName} ${it.strength}" },
                        color = Color.Gray, fontSize = 11.sp,
                    )
                }
            }
            if (advice != null) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("VERDICT", color = Amber, style = Typography.titleMedium)
                    Text(advice.summary, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Role.entries.forEach { role ->
                        val str = advice.after.strength(role)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(role.displayName, color = if (str == 0) FailureRed else Color.White)
                            Text(
                                when (str) { 0 -> "GAP"; 1 -> "thin"; 2 -> "covered"; else -> "strong" },
                                color = if (str == 0) FailureRed else MilitaryYellow,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                if (advice.recommendations.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text("COMPENSATE WITH", color = Amber, style = Typography.titleMedium)
                    }
                    items(advice.recommendations) { rec ->
                        Column(
                            Modifier.fillMaxWidth().border(1.dp, Amber.copy(alpha = 0.3f))
                                .background(DarkGray.copy(alpha = 0.3f)).padding(10.dp)
                        ) {
                            Text(rec.name, color = MilitaryYellow, fontWeight = FontWeight.Bold)
                            Text(rec.reason, color = Color.Gray, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/** Structured damage + rough breakpoints for one stratagem. */
@Composable
fun DamageDetailScreen(viewModel: StratagemViewModel, stratagemId: String, onBack: () -> Unit) {
    val profiles by viewModel.damageProfiles.collectAsState()
    val parts by viewModel.enemyParts.collectAsState()
    val roles by viewModel.roles.collectAsState()
    val profile = profiles.find { it.id == stratagemId }
    val roleTags = roles.find { it.id == stratagemId }?.roles.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        AdvisorTopBar("DAMAGE: ${profile?.name?.uppercase() ?: stratagemId.uppercase()}", onBack)
        LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (roleTags.isNotEmpty()) {
                item {
                    Text("ROLES", color = Amber, style = Typography.titleMedium)
                    Text(roleTags.joinToString("  ") { "${it.role.displayName} ${it.strength}" }, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                }
            }
            item { Text("COMPONENTS", color = Amber, style = Typography.titleMedium) }
            if (profile == null || profile.components.isEmpty()) {
                item {
                    Text(
                        "No structured damage data yet. Raw: ${profile?.rawDamage ?: "unknown"}",
                        color = Color.Gray,
                    )
                }
            } else {
                items(profile.components) { c ->
                    Column(
                        Modifier.fillMaxWidth().border(1.dp, Amber.copy(alpha = 0.3f))
                            .background(DarkGray.copy(alpha = 0.3f)).padding(10.dp)
                    ) {
                        Text(
                            "${c.kind.uppercase()}${c.label?.let { " ($it)" } ?: ""} - ${c.per.replace('_', ' ')}",
                            color = MilitaryYellow, fontWeight = FontWeight.Bold,
                        )
                        Text("Standard damage: ${c.standardDamage.toInt()}", color = Color.White)
                        Text(
                            "Durable damage: ${c.durableDamage?.toInt()?.toString() ?: "unknown"}",
                            color = if (c.durableDamage == null) FailureRed else Color.White,
                        )
                        Text("Armor penetration: ${c.armorPenetration?.let { "AP$it" } ?: "unknown"}", color = Color.White)
                        Text("Confidence: ${c.confidence}", color = Color.Gray, fontSize = 12.sp)
                    }
                }
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("ROUGH BREAKPOINTS (seed enemy parts)", color = Amber, style = Typography.titleMedium)
                    Text(
                        "Ignores %-to-main, overflow and explosion falloff. Values unverified - see DATA_SOURCES.md.",
                        color = Color.Gray, fontSize = 12.sp,
                    )
                }
                items(parts) { part ->
                    val est = Breakpoints.estimate(profile, part)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${part.enemy} ${part.part} (AV${part.armorValue}, ${part.durablePercent}% dur)", color = Color.White, fontSize = 13.sp)
                        Text(
                            when {
                                est.hitsToBreak != null -> "${est.hitsToBreak} hits"
                                est.damagePerHit == 0.0 -> "no pen"
                                else -> "unknown"
                            },
                            color = MilitaryYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}
