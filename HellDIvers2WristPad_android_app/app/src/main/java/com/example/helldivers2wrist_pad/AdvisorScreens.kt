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
import com.example.helldivers2wrist_pad.advisor.CandidateInput
import com.example.helldivers2wrist_pad.advisor.ContextAdvisor
import com.example.helldivers2wrist_pad.advisor.DamageCalc
import com.example.helldivers2wrist_pad.advisor.Faction
import com.example.helldivers2wrist_pad.advisor.LoadoutAdvisor
import com.example.helldivers2wrist_pad.advisor.MissionContext
import com.example.helldivers2wrist_pad.advisor.MissionType
import com.example.helldivers2wrist_pad.advisor.PartExtras
import com.example.helldivers2wrist_pad.advisor.ProfileExtras
import com.example.helldivers2wrist_pad.advisor.Role
import com.example.helldivers2wrist_pad.advisor.SessionInsights
import com.example.helldivers2wrist_pad.advisor.SlotType
import com.example.helldivers2wrist_pad.advisor.StratagemRoles
import com.example.helldivers2wrist_pad.advisor.UsageTracker
import com.example.helldivers2wrist_pad.model.Stratagem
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

/** Compact chip selector; rows wrap by chunking, no experimental layout API. */
@Composable
private fun <T> SelectorRow(
    options: List<T>,
    selected: T,
    perRow: Int,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { option ->
                    val active = option == selected
                    Button(
                        onClick = { onSelect(option) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (active) Amber else Color.DarkGray),
                        shape = MaterialTheme.shapes.extraSmall,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            labelOf(option),
                            color = if (active) NearBlack else Amber,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Map catalog data into context-advisor inputs. Cooldown/uses are free text
 * in the assets ("300s", "Unlimited"); unparseable values stay null and are
 * not penalised. Support weapons that bundle a backpack are not detectable
 * from category alone, so their slot reads as SUPPORT_WEAPON only.
 */
private fun candidateInputs(
    roles: List<StratagemRoles>,
    all: List<Stratagem>,
): List<CandidateInput> {
    val byId = all.associateBy { it.id }
    return roles.map { roleTags ->
        val stratagem = byId[roleTags.id]
        CandidateInput(
            roles = roleTags,
            cooldownSeconds = stratagem?.cooldown?.filter { it.isDigit() }?.toIntOrNull(),
            maxUses = stratagem?.uses?.toIntOrNull(),
            isEagle = stratagem?.category == "Eagle Strikes" &&
                stratagem.name != "Eagle Rearm",
            slot = when (stratagem?.category) {
                "Backpacks" -> SlotType.BACKPACK
                "Support Weapons" -> SlotType.SUPPORT_WEAPON
                else -> SlotType.OTHER
            },
        )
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
    val insights = remember(history, nameOf) {
        SessionInsights.analyze(history) { id -> nameOf[id] ?: id }
    }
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
            if (history.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    Text("INSIGHTS", color = Amber, style = Typography.titleMedium)
                    insights.summaryLines.forEach { line ->
                        Text(line, color = Color.White, fontSize = 13.sp)
                    }
                }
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
    val all by viewModel.allStratagems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    var loadoutIds by remember(roles, selectedIds) {
        mutableStateOf(selectedIds.filter { id -> roles.any { it.id == id } }.take(4).toSet())
    }
    var tryId by remember { mutableStateOf<String?>(null) }
    var pickingTry by remember { mutableStateOf(false) }
    var faction by remember { mutableStateOf(Faction.ANY) }
    var mission by remember { mutableStateOf(MissionType.GENERAL) }
    var difficulty by remember { mutableStateOf(5) }
    val context = MissionContext(faction, mission, difficulty)
    val candidates = remember(roles, all) { candidateInputs(roles, all) }
    val contextWeights = remember(context) { ContextAdvisor.roleWeights(context) }
    val contextPicks = remember(loadoutIds, tryId, candidates, context) {
        val byCandidateId = candidates.associateBy { it.id }
        val loadout = loadoutIds.mapNotNull { byCandidateId[it] } +
            listOfNotNull(tryId?.takeIf { it !in loadoutIds }?.let { byCandidateId[it] })
        if (loadout.isEmpty()) emptyList()
        else ContextAdvisor.rankCandidates(loadout, candidates, context)
    }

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
            item {
                Text("FACTION", color = Amber, style = Typography.titleMedium)
                SelectorRow(Faction.entries, faction, perRow = 4, labelOf = { it.displayName }) {
                    faction = it
                }
                Spacer(Modifier.height(6.dp))
                Text("MISSION", color = Amber, style = Typography.titleMedium)
                SelectorRow(MissionType.entries, mission, perRow = 3, labelOf = { it.displayName }) {
                    mission = it
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("DIFFICULTY $difficulty", color = Amber, style = Typography.titleMedium)
                    Button(
                        onClick = { difficulty = (difficulty - 1).coerceAtLeast(1) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                        shape = MaterialTheme.shapes.extraSmall,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text("-", color = Amber, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { difficulty = (difficulty + 1).coerceAtMost(10) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                        shape = MaterialTheme.shapes.extraSmall,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) { Text("+", color = Amber, fontWeight = FontWeight.Bold) }
                }
                if (contextWeights.reasons.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    contextWeights.reasons.forEach { reason ->
                        Text(reason, color = Color.Gray, fontSize = 12.sp)
                    }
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
            }
            if (contextPicks.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "CONTEXT PICKS (${faction.displayName}, ${mission.displayName}, diff $difficulty)",
                        color = Amber, style = Typography.titleMedium,
                    )
                }
                items(contextPicks) { pick ->
                    Column(
                        Modifier.fillMaxWidth().border(1.dp, Amber.copy(alpha = 0.3f))
                            .background(DarkGray.copy(alpha = 0.3f)).padding(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(pick.name, color = MilitaryYellow, fontWeight = FontWeight.Bold)
                            Text(
                                "%.1f".format(pick.score),
                                color = MilitaryYellow, fontWeight = FontWeight.Bold,
                            )
                        }
                        pick.explanations.forEach { line ->
                            Text(line, color = Color.Gray, fontSize = 12.sp)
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
    var compareId by remember { mutableStateOf<String?>(null) }
    val compareProfile = profiles.find { it.id == compareId }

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
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("COMPARE VS (tap to pick)", color = Amber, style = Typography.titleMedium)
                }
                items(
                    profiles.filter { it.id != stratagemId && it.components.isNotEmpty() }
                        .sortedBy { it.name }
                ) { other ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(
                                if (compareId == other.id) Amber.copy(alpha = 0.2f)
                                else DarkGray.copy(alpha = 0.3f)
                            )
                            .border(1.dp, if (compareId == other.id) Amber else Color.Transparent)
                            .clickable { compareId = if (compareId == other.id) null else other.id }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(other.name, color = Color.White, fontSize = 13.sp)
                    }
                }
                if (compareProfile != null) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${profile.name.uppercase()} VS ${compareProfile.name.uppercase()}",
                            color = Amber, style = Typography.titleMedium,
                        )
                    }
                    items(parts) { part ->
                        // Integration: map the wiki schema fields into the
                        // calculator extras. Pellets/fire-rate live per
                        // component; take the first component that has them.
                        // Explosion inner/outer *damage* is not in the data
                        // (only radii), so it stays unknown. Overflow is a
                        // boolean on the wiki, not a percent, so it stays null.
                        fun extrasOf(p: com.example.helldivers2wrist_pad.advisor.DamageProfile) =
                            ProfileExtras(
                                pellets = p.components.firstNotNullOfOrNull { it.pellets },
                                fireRateRpm = p.components.firstNotNullOfOrNull { it.fireRateRpm }?.toDouble(),
                            )
                        val comparison = DamageCalc.compare(
                            profile, compareProfile, part,
                            partExtras = PartExtras(mainHp = part.mainHp, overflowPercent = part.overflowPercent),
                            aExtras = extrasOf(profile),
                            bExtras = extrasOf(compareProfile),
                        )
                        Text(comparison.verdict, color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
