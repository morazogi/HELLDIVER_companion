package com.example.helldivers2wrist_pad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.helldivers2wrist_pad.advisor.DamageProfile
import com.example.helldivers2wrist_pad.advisor.EnemyPart
import com.example.helldivers2wrist_pad.advisor.Role
import com.example.helldivers2wrist_pad.advisor.StratagemRoles
import com.example.helldivers2wrist_pad.model.Stratagem
import com.example.helldivers2wrist_pad.systems.SystemsLogic
import com.example.helldivers2wrist_pad.ui.theme.Amber
import com.example.helldivers2wrist_pad.ui.theme.DarkGray
import com.example.helldivers2wrist_pad.ui.theme.FailureRed
import com.example.helldivers2wrist_pad.ui.theme.MilitaryYellow
import com.example.helldivers2wrist_pad.ui.theme.NearBlack
import com.example.helldivers2wrist_pad.ui.theme.SuccessGreen
import com.example.helldivers2wrist_pad.ui.theme.Typography
import com.example.helldivers2wrist_pad.viewmodel.StratagemViewModel

/**
 * SYSTEMS: the hub for all data and reference information, split into
 * categories. Internal navigation is local state; [onBack] leaves SYSTEMS,
 * [onDamage] opens the existing damage/breakpoints screen for a stratagem
 * id, [onAdvisor] opens the existing loadout advisor.
 */
private enum class SystemsCategory(val title: String) {
    STRATAGEMS("STRATAGEMS & WEAPONS"),
    ENEMIES("ENEMIES"),
    DAMAGE("DAMAGE & BREAKPOINTS"),
    ADVISOR("LOADOUT ADVISOR"),
    ROLES("ROLES & COVERAGE"),
    SOURCES("DATA SOURCES & COVERAGE"),
}

@Composable
fun SystemsScreen(
    viewModel: StratagemViewModel,
    onBack: () -> Unit,
    onDamage: (String) -> Unit,
    onAdvisor: () -> Unit,
) {
    val stratagems by viewModel.allStratagems.collectAsState()
    val roles by viewModel.roles.collectAsState()
    val profiles by viewModel.damageProfiles.collectAsState()
    val enemyParts by viewModel.enemyParts.collectAsState()

    var category by remember { mutableStateOf<SystemsCategory?>(null) }
    val stats = remember(stratagems, profiles, enemyParts, roles) {
        SystemsLogic.coverage(stratagems, profiles, enemyParts, roles)
    }
    val nothingLoaded = stratagems.isEmpty() && profiles.isEmpty() &&
        enemyParts.isEmpty() && roles.isEmpty()

    Column(modifier = Modifier.fillMaxSize().background(NearBlack)) {
        SystemsTopBar(
            title = category?.title ?: "SYSTEMS",
            backLabel = if (category == null) "BACK" else "CATEGORIES",
            onBack = { if (category == null) onBack() else category = null },
        )
        when (category) {
            null -> SystemsHome(
                stats = stats,
                nothingLoaded = nothingLoaded,
                onSelect = { category = it },
            )
            SystemsCategory.STRATAGEMS -> StratagemsCategory(
                stratagems = stratagems,
                profiles = profiles,
                onDamage = onDamage,
            )
            SystemsCategory.ENEMIES -> EnemiesCategory(enemyParts = enemyParts)
            SystemsCategory.DAMAGE -> DamageCategory(
                stratagems = stratagems,
                profiles = profiles,
                stats = stats,
                onDamage = onDamage,
            )
            SystemsCategory.ADVISOR -> AdvisorCategory(
                stats = stats,
                onAdvisor = onAdvisor,
            )
            SystemsCategory.ROLES -> RolesCategory(roles = roles)
            SystemsCategory.SOURCES -> SourcesCategory(stats = stats)
        }
    }
}

@Composable
private fun SystemsTopBar(title: String, backLabel: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(DarkGray)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Amber, style = Typography.titleLarge)
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
            shape = MaterialTheme.shapes.extraSmall,
        ) { Text(backLabel, color = Amber, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun SystemsHome(
    stats: SystemsLogic.CoverageStats,
    nothingLoaded: Boolean,
    onSelect: (SystemsCategory) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "ALL DATA AND REFERENCE IN ONE PLACE",
                color = MilitaryYellow,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
            Text(
                "Weapons, enemies, damage numbers, roles and where the data came from.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(4.dp))
        }
        if (nothingLoaded) {
            item { LoadingOrEmptyBanner() }
        }
        item {
            CategoryCard(
                title = SystemsCategory.STRATAGEMS.title,
                description = "Every stratagem and support weapon with its damage summary. Tap one for full components and breakpoints.",
                countText = "${stats.profileCount} profiles · ${stats.stratagemCount} stratagems",
                onClick = { onSelect(SystemsCategory.STRATAGEMS) },
            )
        }
        item {
            CategoryCard(
                title = SystemsCategory.ENEMIES.title,
                description = "Enemy body parts by faction: HP, armor value, durable %, fatal parts and explosion resistance.",
                countText = "${stats.enemyCount} enemies · ${stats.enemyPartCount} body parts · ${stats.factionCount} factions",
                onClick = { onSelect(SystemsCategory.ENEMIES) },
            )
        }
        item {
            CategoryCard(
                title = SystemsCategory.DAMAGE.title,
                description = "How standard/durable damage and armor penetration work, then pick a stratagem for breakpoints and comparison.",
                countText = "${stats.profilesWithComponents}/${stats.profileCount} profiles with components",
                onClick = { onSelect(SystemsCategory.DAMAGE) },
            )
        }
        item {
            CategoryCard(
                title = SystemsCategory.ADVISOR.title,
                description = "Pick a stratagem to try and get loadout picks that compensate for the role gaps it leaves.",
                countText = "${stats.roleTaggedCount} role-tagged stratagems",
                onClick = { onSelect(SystemsCategory.ADVISOR) },
            )
        }
        item {
            CategoryCard(
                title = SystemsCategory.ROLES.title,
                description = "Every loadout role, how many stratagems carry it, and at what strength.",
                countText = "${Role.values().size} roles",
                onClick = { onSelect(SystemsCategory.ROLES) },
            )
        }
        item {
            CategoryCard(
                title = SystemsCategory.SOURCES.title,
                description = "Coverage counts, retrieval dates and the unknown-value policy behind every number here.",
                countText = if (stats.retrievedDates.isEmpty()) {
                    "retrieved: unknown"
                } else {
                    "retrieved ${stats.retrievedDates.joinToString(", ")}"
                },
                onClick = { onSelect(SystemsCategory.SOURCES) },
            )
        }
    }
}

@Composable
private fun CategoryCard(
    title: String,
    description: String,
    countText: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, Amber.copy(alpha = 0.5f))
            .background(DarkGray.copy(alpha = 0.3f))
            .clickable { onClick() }
            .padding(14.dp),
    ) {
        Text(title, color = Amber, style = Typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(description, color = Color.White, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text(countText, color = SuccessGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text("OPEN >", color = MilitaryYellow, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun LoadingOrEmptyBanner() {
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, FailureRed.copy(alpha = 0.6f))
            .background(DarkGray.copy(alpha = 0.3f))
            .padding(12.dp),
    ) {
        Text("DATA LOADING OR NOT LOADED", color = FailureRed, fontWeight = FontWeight.Bold)
        Text(
            "No catalog data is loaded yet. Counts update when loading finishes; " +
                "if this stays, asset loading failed.",
            color = Color.White,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun EmptyState(text: String) {
    Text(text, color = Color.Gray, fontSize = 13.sp)
}

/** Chip row; [options] are label to value, null value means "all". */
@Composable
internal fun FilterChips(
    options: List<Pair<String, String?>>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (label, value) ->
                    val active = value == selected
                    Button(
                        onClick = { onSelect(value) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (active) Amber else Color.DarkGray
                        ),
                        shape = MaterialTheme.shapes.extraSmall,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            label,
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

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        label = { Text("SEARCH") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = Amber.copy(alpha = 0.5f),
            focusedBorderColor = Amber,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedLabelColor = Amber,
            unfocusedLabelColor = Color.Gray,
        ),
    )
}

@Composable
private fun StratagemRow(
    stratagem: Stratagem,
    profile: DamageProfile?,
    onDamage: (String) -> Unit,
) {
    val summary = SystemsLogic.damageSummary(profile)
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, Amber.copy(alpha = 0.3f))
            .background(DarkGray.copy(alpha = 0.3f))
            .clickable(enabled = stratagem.id != null) {
                stratagem.id?.let(onDamage)
            }
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stratagem.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                if (stratagem.id != null) "DAMAGE >" else "NO ID",
                color = MilitaryYellow,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            )
        }
        Text(
            listOfNotNull(
                stratagem.category,
                stratagem.cooldown?.let { "cooldown $it" },
                stratagem.uses?.let { "uses $it" },
                stratagem.callInTime?.let { "call-in $it" },
            ).joinToString(" · ").ifEmpty { "category unknown" },
            color = Color.Gray,
            fontSize = 12.sp,
        )
        Text(
            summary.toDisplayText(),
            color = if (summary.hasStructuredData) SuccessGreen else FailureRed,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun StratagemsCategory(
    stratagems: List<Stratagem>,
    profiles: List<DamageProfile>,
    onDamage: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val filtered = remember(stratagems, query, category) {
        SystemsLogic.filterStratagems(stratagems, query, category)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "Tap a stratagem for full damage components, breakpoints and comparison.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            SearchField(query) { query = it }
            Spacer(Modifier.height(8.dp))
            FilterChips(
                options = listOf("ALL" to null) +
                    SystemsLogic.categories(stratagems).map { it.uppercase() to it },
                selected = category,
                onSelect = { category = it },
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "SHOWING ${filtered.size} OF ${stratagems.size}",
                color = MilitaryYellow,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
            )
        }
        if (stratagems.isEmpty()) {
            item { LoadingOrEmptyBanner() }
        } else if (filtered.isEmpty()) {
            item { EmptyState("No stratagems match this search and category filter.") }
        }
        items(filtered, key = { it.id ?: it.name }) { stratagem ->
            StratagemRow(
                stratagem = stratagem,
                profile = stratagem.id?.let { profilesById[it] },
                onDamage = onDamage,
            )
        }
    }
}

@Composable
private fun EnemiesCategory(enemyParts: List<EnemyPart>) {
    var faction by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    val groups = remember(enemyParts, faction) {
        SystemsLogic.groupEnemies(enemyParts, faction)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "Tap an enemy to expand its body parts. Missing values read unknown; nothing is guessed.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            FilterChips(
                options = listOf("ALL FACTIONS" to null) +
                    SystemsLogic.factions(enemyParts).map { it.uppercase() to it },
                selected = faction,
                onSelect = { faction = it },
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "SHOWING ${groups.size} ENEMIES",
                color = MilitaryYellow,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
            )
        }
        if (enemyParts.isEmpty()) {
            item { LoadingOrEmptyBanner() }
        } else if (groups.isEmpty()) {
            item { EmptyState("No enemies for this faction filter.") }
        }
        items(groups, key = { "${it.faction}/${it.enemy}" }) { group ->
            val key = "${group.faction}/${group.enemy}"
            val isExpanded = key in expanded
            Column(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, Amber.copy(alpha = 0.3f))
                    .background(DarkGray.copy(alpha = 0.3f))
                    .padding(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable {
                            expanded = if (isExpanded) expanded - key else expanded + key
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(group.enemy, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(
                            "${group.faction} · ${group.parts.size} body parts",
                            color = Color.Gray,
                            fontSize = 12.sp,
                        )
                    }
                    Text(
                        if (isExpanded) "COLLAPSE ^" else "EXPAND v",
                        color = MilitaryYellow,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                    )
                }
                if (isExpanded) {
                    Spacer(Modifier.height(8.dp))
                    EnemyImagePanel(group.faction, group.enemy, group.parts)
                    Spacer(Modifier.height(8.dp))
                    group.parts.forEach { part ->
                        EnemyPartRow(part)
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun EnemyPartRow(part: EnemyPart) {
    fun unknown(value: Any?): String = value?.toString() ?: "unknown"
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, Amber.copy(alpha = 0.2f))
            .padding(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(part.part, color = MilitaryYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                if (part.fatal) "FATAL" else "NOT FATAL",
                color = if (part.fatal) FailureRed else Color.Gray,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            )
        }
        Text(
            "HP ${unknown(part.hp)} · AV${part.armorValue} · durable ${part.durablePercent}%",
            color = Color.White,
            fontSize = 12.sp,
        )
        Text(
            "%-to-main ${unknown(part.percentToMain)} · " +
                "ExDR ${part.explosionDamageResistancePercent?.let { "$it%" } ?: "unknown"} · " +
                "main HP ${unknown(part.mainHp)}",
            color = Color.White,
            fontSize = 12.sp,
        )
        Text(
            "overflow ${part.overflowPercent?.let { "$it%" } ?: "unknown"} · " +
                "constitution ${unknown(part.constitution)} · confidence ${part.confidence}",
            color = Color.Gray,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun DamageCategory(
    stratagems: List<Stratagem>,
    profiles: List<DamageProfile>,
    stats: SystemsLogic.CoverageStats,
    onDamage: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val profilesById = remember(profiles) { profiles.associateBy { it.id } }
    val filtered = remember(stratagems, query) {
        SystemsLogic.filterStratagems(stratagems, query, null)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("HOW THE NUMBERS WORK", color = Amber, style = Typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Standard damage applies to the non-durable share of a body part; " +
                    "durable damage applies to its durable share. The two blend by the " +
                    "part's durable %.",
                color = Color.White,
                fontSize = 13.sp,
            )
            Text(
                "Armor: AP above the part's AV deals 100%, AP equal to AV deals 65%, " +
                    "AP below AV deals 0. Explosions are further reduced by the part's ExDR.",
                color = Color.White,
                fontSize = 13.sp,
            )
            Text(
                "A breakpoint is how many hits break a part. When durable damage or AP " +
                    "is unknown, the result stays unknown instead of being guessed. " +
                    "Currently ${stats.durableKnownCount}/${stats.componentCount} components " +
                    "have known durable damage.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "PICK A STRATAGEM FOR BREAKPOINTS AND COMPARISON",
                color = MilitaryYellow,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            SearchField(query) { query = it }
        }
        if (stratagems.isEmpty()) {
            item { LoadingOrEmptyBanner() }
        } else if (filtered.isEmpty()) {
            item { EmptyState("No stratagems match this search.") }
        }
        items(filtered, key = { it.id ?: it.name }) { stratagem ->
            StratagemRow(
                stratagem = stratagem,
                profile = stratagem.id?.let { profilesById[it] },
                onDamage = onDamage,
            )
        }
    }
}

@Composable
private fun AdvisorCategory(
    stats: SystemsLogic.CoverageStats,
    onAdvisor: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, Amber.copy(alpha = 0.5f))
                    .background(DarkGray.copy(alpha = 0.3f))
                    .padding(14.dp),
            ) {
                Text("LOADOUT ADVISOR", color = Amber, style = Typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Trying a new stratagem? The advisor reads its roles, finds the " +
                        "gaps it leaves in your loadout for the enemy faction, mission " +
                        "type and difficulty, and recommends picks that compensate — " +
                        "with cooldown, limited uses, Eagle pool and backpack conflicts " +
                        "explained per pick.",
                    color = Color.White,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${stats.roleTaggedCount} role-tagged stratagems · ${Role.values().size} roles",
                    color = SuccessGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onAdvisor,
                    colors = ButtonDefaults.buttonColors(containerColor = Amber),
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "OPEN LOADOUT ADVISOR >",
                        color = NearBlack,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        if (stats.roleTaggedCount == 0) {
            item { LoadingOrEmptyBanner() }
        }
    }
}

@Composable
private fun RolesCategory(roles: List<StratagemRoles>) {
    var expanded by remember { mutableStateOf<Set<Role>>(emptySet()) }
    val coverage = remember(roles) { SystemsLogic.roleCoverage(roles) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "Role tags are judgement calls for loadout advice, not game data. " +
                    "Strength: PRIMARY (3), SECONDARY (2), INCIDENTAL (1). Tap a role to list its stratagems.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
        }
        if (roles.isEmpty()) {
            item { LoadingOrEmptyBanner() }
        }
        items(coverage, key = { it.role.name }) { roleCoverage ->
            val isExpanded = roleCoverage.role in expanded
            Column(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, Amber.copy(alpha = 0.3f))
                    .background(DarkGray.copy(alpha = 0.3f))
                    .padding(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable {
                            expanded = if (isExpanded) {
                                expanded - roleCoverage.role
                            } else {
                                expanded + roleCoverage.role
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            roleCoverage.role.displayName.uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Without it: ${roleCoverage.role.gapHint}",
                            color = Color.Gray,
                            fontSize = 12.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "${roleCoverage.count} stratagems",
                            color = SuccessGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                        Text(
                            if (isExpanded) "COLLAPSE ^" else "EXPAND v",
                            color = MilitaryYellow,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                        )
                    }
                }
                if (isExpanded) {
                    Spacer(Modifier.height(8.dp))
                    if (roleCoverage.entries.isEmpty()) {
                        EmptyState("No stratagem carries this role in the loaded data.")
                    }
                    roleCoverage.entries.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(entry.name, color = Color.White, fontSize = 13.sp)
                            Text(
                                SystemsLogic.strengthLabel(entry.strength),
                                color = MilitaryYellow,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourcesCategory(stats: SystemsLogic.CoverageStats) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("COVERAGE (COUNTED FROM LOADED DATA)", color = Amber, style = Typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            StatRow("Stratagems in catalog", "${stats.stratagemCount}")
            StatRow("Damage profiles", "${stats.profileCount}")
            StatRow(
                "Profiles with components",
                "${stats.profilesWithComponents}/${stats.profileCount}",
            )
            StatRow("Damage components", "${stats.componentCount}")
            StatRow(
                "Components with known durable damage",
                "${stats.durableKnownCount}/${stats.componentCount}",
            )
            StatRow(
                "Components with known armor penetration",
                "${stats.armorPenetrationKnownCount}/${stats.componentCount}",
            )
            StatRow("Enemies", "${stats.enemyCount}")
            StatRow("Enemy body parts", "${stats.enemyPartCount}")
            StatRow("Factions", "${stats.factionCount}")
            StatRow("Role-tagged stratagems", "${stats.roleTaggedCount}")
            StatRow("Wiki-sourced records", "${stats.wikiSourcedCount}")
            StatRow(
                "Retrieved at",
                if (stats.retrievedDates.isEmpty()) {
                    "unknown"
                } else {
                    stats.retrievedDates.joinToString(", ")
                },
            )
        }
        if (stats.profileCount == 0 && stats.enemyPartCount == 0) {
            item { LoadingOrEmptyBanner() }
        }
        item {
            Spacer(Modifier.height(4.dp))
            Text("PROFILE PARSE STATUS", color = Amber, style = Typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            if (stats.parseStatusCounts.isEmpty()) {
                EmptyState("No damage profiles loaded, so no parse status to report.")
            } else {
                stats.parseStatusCounts.forEach { (status, count) ->
                    StatRow(status, "$count")
                }
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            Text("SOURCES AND POLICY", color = Amber, style = Typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Damage and enemy anatomy numbers come from helldivers.wiki.gg " +
                    "(attack-data module and enemy pages), retrieved on the dates above. " +
                    "Older values parsed from the catalog's free-text strings are marked " +
                    "unverified in their confidence field.",
                color = Color.White,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Unknown policy: a missing value stays unknown everywhere in SYSTEMS. " +
                    "Durable damage, AP, part HP and similar fields are never estimated " +
                    "or filled in, and breakpoints that would need a guessed value are " +
                    "reported as unknown.",
                color = Color.White,
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Wiki values can lag balance patches. Full provenance, contradictions " +
                    "found and remaining gaps are documented in DATA_SOURCES.md in the repo.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(value, color = MilitaryYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}
