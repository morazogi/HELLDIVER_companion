package com.example.helldivers2wrist_pad

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.helldivers2wrist_pad.model.Direction
import com.example.helldivers2wrist_pad.model.Stratagem
import com.example.helldivers2wrist_pad.network.Message
import com.example.helldivers2wrist_pad.network.WebSocketManager
import com.example.helldivers2wrist_pad.ui.theme.*
import com.example.helldivers2wrist_pad.viewmodel.StratagemViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.*
import javax.inject.Inject
import kotlin.math.abs

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var webSocketManager: WebSocketManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = NearBlack,
                    primary = Amber,
                    secondary = MilitaryYellow,
                    surface = DarkGray
                ),
                typography = Typography
            ) {
                HDWristPadContent(webSocketManager)
            }
        }
    }
}

@Composable
fun HDWristPadContent(webSocketManager: WebSocketManager, viewModel: StratagemViewModel = hiltViewModel()) {
    val connectionState by webSocketManager.connectionState.collectAsState()
    var currentScreen by remember { mutableStateOf(Screen.LOADOUT_SELECT) }
    var damageStratagemId by remember { mutableStateOf<String?>(null) }
    var damageReturnScreen by remember { mutableStateOf(Screen.LOADOUT_SELECT) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Surface(modifier = Modifier.fillMaxSize(), color = NearBlack) {
        if (connectionState is WebSocketManager.ConnectionState.Disconnected || connectionState is WebSocketManager.ConnectionState.Failed) {
            ConnectionScreen(webSocketManager)
            // Reset to loadout select for next connection
            LaunchedEffect(Unit) {
                currentScreen = Screen.LOADOUT_SELECT
            }
        } else if (connectionState is WebSocketManager.ConnectionState.Connecting) {
            Box(contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Amber)
                    Spacer(Modifier.height(16.dp))
                    Text("ESTABLISHING UPLINK...", color = Amber, style = Typography.labelSmall)
                }
            }
        } else {
            when (currentScreen) {
                Screen.MAIN -> MainScreen(
                    webSocketManager = webSocketManager,
                    onModuleSelect = { module ->
                        when (module) {
                            Module.STRATAGEMS -> {
                                viewModel.startSession()
                                currentScreen = Screen.STRATAGEM_MODULE
                            }
                            else -> Toast.makeText(context, "MODULE OFFLINE - COMING SOON", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                Screen.LOADOUT_SELECT -> LoadoutSelectionScreen(
                    viewModel = viewModel,
                    onAdvisor = { currentScreen = Screen.ADVISOR },
                    onDamage = { id ->
                        damageStratagemId = id
                        damageReturnScreen = Screen.LOADOUT_SELECT
                        currentScreen = Screen.DAMAGE
                    },
                    onStart = {
                        currentScreen = Screen.MAIN
                    },
                    onBack = { 
                        webSocketManager.disconnect()
                    }
                )
                Screen.STRATAGEM_MODULE -> StratagemModule(
                    viewModel = viewModel,
                    webSocketManager = webSocketManager,
                    onDebrief = { currentScreen = Screen.DEBRIEF },
                    onExit = {
                        currentScreen = Screen.MAIN
                    },
                    onFreeInput = {
                        scope.launch {
                            webSocketManager.sendMessage(Message.ModeEnter(UUID.randomUUID().toString()))
                            currentScreen = Screen.FREE_INPUT
                        }
                    },
                    onStratagemSelect = { stratagem ->
                        scope.launch {
                            viewModel.selectStratagem(stratagem)
                            webSocketManager.sendMessage(Message.ModeEnter(UUID.randomUUID().toString()))
                            currentScreen = Screen.STRATAGEM_INPUT
                        }
                    }
                )
                Screen.STRATAGEM_INPUT -> StratagemInputScreen(
                    viewModel = viewModel,
                    webSocketManager = webSocketManager,
                    onBack = {
                        scope.launch {
                            webSocketManager.sendMessage(Message.ModeExit(UUID.randomUUID().toString()))
                            viewModel.clearActiveStratagem()
                            currentScreen = Screen.STRATAGEM_MODULE
                        }
                    },
                    onSuccess = {
                        scope.launch {
                            webSocketManager.sendMessage(Message.ModeExit(UUID.randomUUID().toString()))
                            viewModel.clearActiveStratagem()
                            currentScreen = Screen.STRATAGEM_MODULE
                        }
                    }
                )
                Screen.DEBRIEF -> SessionSummaryScreen(
                    viewModel = viewModel,
                    onBack = { currentScreen = Screen.STRATAGEM_MODULE }
                )
                Screen.ADVISOR -> LoadoutAdvisorScreen(
                    viewModel = viewModel,
                    onBack = { currentScreen = Screen.LOADOUT_SELECT }
                )
                Screen.DAMAGE -> DamageDetailScreen(
                    viewModel = viewModel,
                    stratagemId = damageStratagemId ?: "",
                    onBack = { currentScreen = damageReturnScreen }
                )
                Screen.FREE_INPUT -> FreeInputScreen(
                    webSocketManager = webSocketManager,
                    onBack = {
                        scope.launch {
                            webSocketManager.sendMessage(Message.ModeExit(UUID.randomUUID().toString()))
                            currentScreen = Screen.STRATAGEM_MODULE
                        }
                    }
                )
            }
        }
    }
}

enum class Screen { MAIN, LOADOUT_SELECT, STRATAGEM_MODULE, STRATAGEM_INPUT, FREE_INPUT, DEBRIEF, ADVISOR, DAMAGE }
enum class Module { STRATAGEMS, MAP, SYSTEMS }

@Composable
fun ConnectionScreen(webSocketManager: WebSocketManager) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("conn_prefs", Context.MODE_PRIVATE) }
    
    var ip by remember { mutableStateOf(prefs.getString("last_ip", "192.168.1.100") ?: "") }
    var port by remember { mutableStateOf(prefs.getString("last_port", "8765") ?: "") }
    val connectionState by webSocketManager.connectionState.collectAsState()
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("HD WRISTPAD", color = Amber, style = Typography.titleLarge, fontSize = 40.sp)
        Text("SYSTEM READY - DISCONNECTED", color = Amber.copy(alpha = 0.6f), style = Typography.labelSmall)
        
        if (connectionState is WebSocketManager.ConnectionState.Failed) {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = FailureRed, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text((connectionState as WebSocketManager.ConnectionState.Failed).message.uppercase(), color = FailureRed, style = Typography.labelSmall)
            }
        }

        Spacer(Modifier.height(32.dp))
        OutlinedTextField(
            value = ip,
            onValueChange = { ip = it },
            label = { Text("HOST IP ADDRESS") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Amber.copy(alpha = 0.5f), focusedBorderColor = Amber)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = port,
            onValueChange = { port = it },
            label = { Text("PORT") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Amber.copy(alpha = 0.5f), focusedBorderColor = Amber)
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { 
                prefs.edit().putString("last_ip", ip).putString("last_port", port).apply()
                webSocketManager.connect(ip, port.toIntOrNull() ?: 8765)
            },
            colors = ButtonDefaults.buttonColors(containerColor = Amber),
            shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.width(240.dp)
        ) {
            // Feature 2: Connect button
            Text("CONNECT", color = NearBlack, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun MainScreen(webSocketManager: WebSocketManager, onModuleSelect: (Module) -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize().padding(2.dp)) {
            Panel("STRATAGEMS", Modifier.weight(1f)) { onModuleSelect(Module.STRATAGEMS) }
            Panel("MAP", Modifier.weight(1f), isPlaceholder = true) { onModuleSelect(Module.MAP) }
            Panel("SYSTEMS", Modifier.weight(1f), isPlaceholder = true) { onModuleSelect(Module.SYSTEMS) }
        }
        
        // Feature 2: Disconnect button
        Button(
            onClick = { webSocketManager.disconnect() },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray.copy(alpha = 0.5f)),
            shape = MaterialTheme.shapes.extraSmall
        ) {
            Text("DISCONNECT", color = Amber, style = Typography.labelSmall)
        }
    }
}

@Composable
fun RowScope.Panel(title: String, modifier: Modifier, isPlaceholder: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(2.dp)
            .border(1.dp, if (isPlaceholder) Color.Transparent else Amber.copy(alpha = 0.3f))
            .clickable(onClick = onClick)
            .background(if (isPlaceholder) DarkGray.copy(alpha = 0.1f) else DarkGray.copy(alpha = 0.4f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = if (isPlaceholder) Color.DarkGray else Amber, style = Typography.titleLarge)
            if (isPlaceholder) {
                Text("OFFLINE", color = Color.DarkGray, style = Typography.labelSmall)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoadoutSelectionScreen(viewModel: StratagemViewModel, onStart: () -> Unit, onBack: () -> Unit, onAdvisor: () -> Unit = {}, onDamage: (String) -> Unit = {}) {
    val allStratagems by viewModel.allStratagems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    var hoveredStratagem by remember { mutableStateOf<Stratagem?>(null) }

    val categorizedStratagems = remember(allStratagems) {
        allStratagems.groupBy { it.category ?: "OTHER" }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkGray)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("MISSION LOADOUT (${selectedIds.size}/20)", color = Amber, style = Typography.titleLarge)
                Row {
                    TextButton(onClick = onAdvisor) { Text("ADVISOR", color = MilitaryYellow) }
                    TextButton(onClick = onBack) { Text("CANCEL", color = Color.Gray) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onStart,
                        enabled = selectedIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Amber),
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text("CONFIRM LOADOUT", color = NearBlack, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (selectedIds.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    selectedIds.forEach { id ->
                        val stratagem = allStratagems.find { it.id == id }
                        if (stratagem != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(stratagem.iconPath)
                                    .crossfade(true)
                                    .decoderFactory(coil.decode.SvgDecoder.Factory())
                                    .build(),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(32.dp)
                                    .border(1.dp, Amber.copy(alpha = 0.5f))
                                    .background(Amber.copy(alpha = 0.1f))
                                    .clickable { viewModel.toggleSelection(id) }
                            )
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxSize()) {
            // Left Side: Categorized Grid
            LazyColumn(
                modifier = Modifier
                    .weight(1.2f)
                    .fillMaxHeight()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Sorting categories to be consistent
                val sortedCategories = categorizedStratagems.keys.sorted()
                
                sortedCategories.forEach { category ->
                    val stratagems = categorizedStratagems[category] ?: emptyList()
                    item {
                        Text(
                            text = category.uppercase(),
                            color = Amber.copy(alpha = 0.7f),
                            style = Typography.labelSmall,
                            modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            stratagems.forEach { stratagem ->
                                val isSelected = selectedIds.contains(stratagem.id ?: "")
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .background(if (isSelected) Amber.copy(alpha = 0.2f) else DarkGray.copy(alpha = 0.3f))
                                        .border(1.dp, if (isSelected) Amber else Color.Transparent)
                                        .clickable { 
                                            viewModel.toggleSelection(stratagem.id ?: "")
                                            hoveredStratagem = stratagem
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(stratagem.iconPath)
                                            .crossfade(true)
                                            .decoderFactory(coil.decode.SvgDecoder.Factory())
                                            .build(),
                                        contentDescription = null,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right Side: Info Panel
            Box(
                modifier = Modifier
                    .weight(0.8f)
                    .fillMaxHeight()
                    .background(NearBlack.copy(alpha = 0.5f))
                    .padding(16.dp)
            ) {
                val info = hoveredStratagem ?: allStratagems.firstOrNull()
                if (info != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(info.iconPath)
                                    .crossfade(true)
                                    .decoderFactory(coil.decode.SvgDecoder.Factory())
                                    .build(),
                                contentDescription = null,
                                modifier = Modifier.size(64.dp).background(DarkGray.copy(alpha = 0.2f)).padding(4.dp)
                            )
                            Spacer(Modifier.width(16.dp))
                            Column {
                                Text(info.name.uppercase(), color = Amber, style = Typography.titleLarge, fontSize = 24.sp)
                                Text(info.category?.uppercase() ?: "", color = Color.Gray, style = Typography.labelSmall)
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // Sequence Preview
                        Text("ACTIVATION SEQUENCE", color = Color.Gray, style = Typography.labelSmall)
                        Row(modifier = Modifier.padding(top = 4.dp)) {
                            info.sequence.forEach { dir ->
                                val arrowIconPath = "file:///android_asset/a/Stratagem_Arrow_${dir.name.lowercase().replaceFirstChar { it.uppercase() }}.svg"
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(arrowIconPath)
                                        .crossfade(true)
                                        .decoderFactory(coil.decode.SvgDecoder.Factory())
                                        .build(),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp).padding(end = 4.dp),
                                    colorFilter = ColorFilter.tint(Amber)
                                )
                            }
                        }

                        Spacer(Modifier.height(24.dp))

                        // Stats
                        InfoStat("CALL-IN TIME", info.callInTime ?: "N/A")
                        InfoStat("COOLDOWN", info.cooldown ?: "N/A")
                        InfoStat("USES", info.uses ?: "N/A")

                        if (!info.damage.isNullOrEmpty()) {
                            InfoStat("DAMAGE", info.damage)
                        }

                        // Armor Penetration
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { info.id?.let(onDamage) },
                            colors = ButtonDefaults.buttonColors(containerColor = Amber),
                            shape = MaterialTheme.shapes.extraSmall
                        ) {
                            Text("DAMAGE + BREAKPOINTS", color = NearBlack, fontWeight = FontWeight.Bold)
                        }

                        if (!info.armorPenetration.isNullOrEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Text("ARMOR PENETRATION", color = Color.Gray, style = Typography.labelSmall)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                val apRegex = Regex("(\\d+)")
                                val apLevel = apRegex.find(info.armorPenetration)?.value ?: "0"
                                val apIconPath = "file:///android_asset/p/Armor_AV${apLevel}_Icon.webp"
                                
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(apIconPath)
                                        .build(),
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(info.armorPenetration, color = Color.White, style = Typography.bodyMedium)
                            }
                        }
                    }
                } else {
                    Text("SELECT A STRATAGEM", color = Color.DarkGray, modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

@Composable
fun InfoStat(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.Gray, style = Typography.bodySmall)
        Text(value.uppercase(), color = Color.White, style = Typography.bodySmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun StratagemModule(
    viewModel: StratagemViewModel,
    webSocketManager: WebSocketManager,
    onDebrief: () -> Unit = {},
    onExit: () -> Unit,
    onFreeInput: () -> Unit,
    onStratagemSelect: (Stratagem) -> Unit
) {
    val allStratagems by viewModel.allStratagems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val cooldowns by viewModel.cooldowns.collectAsState()
    val remainingUses by viewModel.remainingUses.collectAsState()
    val isRearming by viewModel.isRearming.collectAsState()
    val sessionUses by viewModel.sessionUses.collectAsState()
    val connectionState by webSocketManager.connectionState.collectAsState()
    
    // Pulse for real-time timer updates
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(cooldowns) {
        if (cooldowns.isNotEmpty()) {
            while (true) {
                currentTime = System.currentTimeMillis()
                kotlinx.coroutines.delay(100)
            }
        }
    }

    // Maintain the full active loadout order at all times (Fixed Grid)
    val activeLoadout = remember(selectedIds, allStratagems) {
        allStratagems.filter { it.id?.let { id -> selectedIds.contains(id) } ?: false }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().background(DarkGray).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("STRATAGEM COMPUTER", color = Amber, style = Typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(if (connectionState is WebSocketManager.ConnectionState.Connected) SuccessGreen else FailureRed))
                    Spacer(Modifier.width(8.dp))
                    Text(if (connectionState is WebSocketManager.ConnectionState.Connected) "LINK ACTIVE" else "CONNECTION LOST", color = Color.Gray, style = Typography.labelSmall)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onDebrief,
                    colors = ButtonDefaults.buttonColors(containerColor = DarkGray),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text("DEBRIEF", color = Amber, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onFreeInput,
                    colors = ButtonDefaults.buttonColors(containerColor = MilitaryYellow),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text("FREE INPUT", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onExit,
                    colors = ButtonDefaults.buttonColors(containerColor = FailureRed),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text("EXIT", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Stratagem Icon Grid (clickable tiles, no swipe input here)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
        ) {
            val n = activeLoadout.size
            if (n > 0) {
                var bestColCount = 1
                var maxSquareSize = 0f
                for (c in 1..n) {
                    val r = (n + c - 1) / c
                    val totalSpacingW = (c - 1) * 4f
                    val totalSpacingH = (r - 1) * 4f
                    val itemWidth = (maxWidth.value - totalSpacingW) / c
                    val itemHeight = (maxHeight.value - totalSpacingH) / r
                    val squareSize = minOf(itemWidth, itemHeight)
                    if (squareSize > maxSquareSize) {
                        maxSquareSize = squareSize
                        bestColCount = c
                    }
                }
                
                val columnCount = bestColCount
                val rowCount = (n + columnCount - 1) / columnCount
                
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    for (i in 0 until rowCount) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (j in 0 until columnCount) {
                                val index = i * columnCount + j
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (index < n) {
                                    val stratagem = activeLoadout[index]
                                    val cooldownEndTime = cooldowns[stratagem.id] ?: 0L
                                    val timeLeftMs = cooldownEndTime - currentTime
                                    val isOnCooldown = timeLeftMs > 0
                                    
                                    val isEagle = stratagem.category == "Eagle Strikes"
                                    val currentUses = remainingUses[stratagem.id] ?: 0
                                    val isOutOfUses = isEagle && stratagem.name != "Eagle Rearm" && currentUses == 0
                                    
                                    val noEaglesUsed = isEagle && stratagem.name == "Eagle Rearm" && run {
                                        val eagleStrats = activeLoadout.filter { it.category == "Eagle Strikes" && it.name != "Eagle Rearm" }
                                        eagleStrats.all { e -> (remainingUses[e.id] ?: 0) == (e.uses?.toIntOrNull() ?: 0) }
                                    }

                                    val isGloballyDisabled = isOutOfUses || noEaglesUsed || (isRearming && isEagle)
                                    val isDisabled = isOnCooldown || isGloballyDisabled

                                    val totalCooldownSec = if (isRearming && isEagle) 120L 
                                                         else if (isEagle && stratagem.name != "Eagle Rearm") 15L
                                                         else stratagem.cooldown?.filter { it.isDigit() }?.toLongOrNull() ?: 1L
                                    val progress = if (isOnCooldown) (timeLeftMs.toFloat() / (totalCooldownSec * 1000f)) else 0f

                                    StratagemTile(
                                        stratagem = stratagem,
                                        isOnCooldown = isDisabled,
                                        cooldownSeconds = if (isOnCooldown) (timeLeftMs / 1000).toInt() else 0,
                                        cooldownProgress = progress,
                                        usesLeft = if (isEagle && stratagem.name != "Eagle Rearm") currentUses else null,
                                        sessionUseCount = sessionUses[stratagem.id] ?: 0,
                                        onClick = { if (!isDisabled) onStratagemSelect(stratagem) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
fun StratagemTile(
    stratagem: Stratagem,
    isOnCooldown: Boolean,
    cooldownSeconds: Int,
    cooldownProgress: Float,
    usesLeft: Int?,
    sessionUseCount: Int = 0,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(if (isOnCooldown) Color.Black.copy(alpha = 0.4f) else DarkGray.copy(alpha = 0.4f))
            .border(
                if (sessionUseCount == 0 && !isOnCooldown) 2.dp else 1.dp,
                when {
                    isOnCooldown -> Color.Transparent
                    sessionUseCount == 0 -> MilitaryYellow // not used yet this mission
                    else -> Amber.copy(alpha = 0.3f)
                }
            )
            .clickable(enabled = !isOnCooldown, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        // Cooldown progress bar overlay
        if (isOnCooldown && cooldownProgress > 0) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(cooldownProgress)
                    .background(Amber.copy(alpha = 0.15f))
                    .align(Alignment.CenterStart)
            )
        }

        // Stratagem Icon
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(stratagem.iconPath)
                .crossfade(true)
                .decoderFactory(coil.decode.SvgDecoder.Factory())
                .build(),
            contentDescription = stratagem.name,
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            contentScale = ContentScale.Fit,
            colorFilter = if (isOnCooldown) {
                ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })
            } else null
        )

        // Cooldown Timer
        if (isOnCooldown && cooldownSeconds > 0) {
            Text(
                text = "${cooldownSeconds}S",
                color = Color.White.copy(alpha = 0.8f),
                style = Typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.4f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Session use count (Bottom Left); "NEW" until first called in
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(if (sessionUseCount == 0) MilitaryYellow.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = if (sessionUseCount == 0) "UNUSED" else "USED x$sessionUseCount",
                color = if (sessionUseCount == 0) Color.Black else Amber,
                fontWeight = FontWeight.Black,
                fontSize = 11.sp
            )
        }

        // Remaining Uses (Top Right)
        if (usesLeft != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(if (usesLeft > 0) MilitaryYellow.copy(alpha = 0.85f) else Color.DarkGray.copy(alpha = 0.85f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "x$usesLeft",
                    color = Color.Black,
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun StratagemInputScreen(
    viewModel: StratagemViewModel,
    webSocketManager: WebSocketManager,
    onBack: () -> Unit,
    onSuccess: () -> Unit
) {
    val activeStratagem by viewModel.activeStratagem.collectAsState()
    val currentInputIndex by viewModel.currentInputIndex.collectAsState()
    val isSuccess by viewModel.isSuccess.collectAsState()
    val isFailure by viewModel.isFailure.collectAsState()
    val connectionState by webSocketManager.connectionState.collectAsState()

    val stratagem = activeStratagem ?: return

    val density = LocalDensity.current
    val minSwipePx = with(density) { 80.dp.toPx() }

    // Auto-navigate back on success (delay must be < ViewModel's 500ms reset)
    LaunchedEffect(isSuccess) {
        if (isSuccess) {
            kotlinx.coroutines.delay(400)
            onSuccess()
        }
    }

    val flashColor by animateColorAsState(
        targetValue = when {
            isSuccess -> SuccessGreen.copy(alpha = 0.4f)
            isFailure -> FailureRed.copy(alpha = 0.4f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 200),
        label = "flash"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(flashColor)
            .pointerInput(Unit) {
                var totalDrag = androidx.compose.ui.geometry.Offset.Zero
                detectDragGestures(
                    onDragStart = { totalDrag = androidx.compose.ui.geometry.Offset.Zero },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalDrag += dragAmount
                    },
                    onDragEnd = {
                        val dx = totalDrag.x
                        val dy = totalDrag.y
                        if (abs(dx) > abs(dy)) {
                            if (abs(dx) > minSwipePx) {
                                viewModel.onGesture(if (dx > 0) Direction.RIGHT else Direction.LEFT)
                            }
                        } else {
                            if (abs(dy) > minSwipePx) {
                                viewModel.onGesture(if (dy > 0) Direction.DOWN else Direction.UP)
                            }
                        }
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Top bar with back button
            Row(
                modifier = Modifier.fillMaxWidth().background(DarkGray).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("INPUT SEQUENCE", color = Amber, style = Typography.titleLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(if (connectionState is WebSocketManager.ConnectionState.Connected) SuccessGreen else FailureRed))
                        Spacer(Modifier.width(8.dp))
                        Text("CTRL HELD", color = SuccessGreen, style = Typography.labelSmall)
                    }
                }
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text("BACK", color = Amber, fontWeight = FontWeight.Bold)
                }
            }

            // Main content: stratagem info + arrow sequence
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Stratagem icon
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(stratagem.iconPath)
                        .crossfade(true)
                        .decoderFactory(coil.decode.SvgDecoder.Factory())
                        .build(),
                    contentDescription = stratagem.name,
                    modifier = Modifier
                        .size(80.dp)
                        .background(Amber.copy(alpha = 0.1f))
                        .border(1.dp, Amber.copy(alpha = 0.3f))
                        .padding(4.dp),
                    contentScale = ContentScale.Fit
                )

                Spacer(Modifier.height(12.dp))

                // Stratagem name
                Text(
                    text = stratagem.name.uppercase(),
                    color = Amber,
                    style = Typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                )

                Spacer(Modifier.height(32.dp))

                // Arrow sequence with visual progress
                Text("SWIPE THE CODE", color = Color.Gray, style = Typography.labelSmall)
                Spacer(Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    stratagem.sequence.forEachIndexed { index, dir ->
                        val arrowIconPath = "file:///android_asset/a/Stratagem_Arrow_${dir.name.lowercase().replaceFirstChar { it.uppercase() }}.svg"

                        val arrowColor = when {
                            index < currentInputIndex -> Color.Gray.copy(alpha = 0.4f)  // Already entered → grayed out
                            index == currentInputIndex -> Color.White                    // Next to enter → bright
                            else -> Amber.copy(alpha = 0.6f)                             // Upcoming → normal amber
                        }

                        val arrowSize = if (index == currentInputIndex) 44.dp else 36.dp

                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(arrowIconPath)
                                .crossfade(true)
                                .decoderFactory(coil.decode.SvgDecoder.Factory())
                                .build(),
                            contentDescription = dir.name,
                            modifier = Modifier.size(arrowSize),
                            colorFilter = ColorFilter.tint(arrowColor)
                        )
                    }
                }

                Spacer(Modifier.height(48.dp))

                // Progress indicator
                Text(
                    text = "${currentInputIndex} / ${stratagem.sequence.size}",
                    color = Amber.copy(alpha = 0.6f),
                    style = Typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun FreeInputScreen(
    webSocketManager: WebSocketManager,
    onBack: () -> Unit
) {
    val connectionState by webSocketManager.connectionState.collectAsState()
    val scope = rememberCoroutineScope()
    
    var lastInput by remember { mutableStateOf<Pair<Long, Direction>?>(null) }
    var flashAlpha by remember { mutableStateOf(0f) }

    LaunchedEffect(lastInput) {
        if (lastInput != null) {
            flashAlpha = 1f
            kotlinx.coroutines.delay(200)
            flashAlpha = 0f
        }
    }

    val density = LocalDensity.current
    val minSwipePx = with(density) { 80.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NearBlack)
            .pointerInput(Unit) {
                var totalDrag = androidx.compose.ui.geometry.Offset.Zero
                detectDragGestures(
                    onDragStart = { totalDrag = androidx.compose.ui.geometry.Offset.Zero },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        totalDrag += dragAmount
                    },
                    onDragEnd = {
                        val dx = totalDrag.x
                        val dy = totalDrag.y
                        if (abs(dx) > abs(dy)) {
                            if (abs(dx) > minSwipePx) {
                                val dir = if (dx > 0) Direction.RIGHT else Direction.LEFT
                                lastInput = System.currentTimeMillis() to dir
                                scope.launch { webSocketManager.sendMessage(Message.Input(java.util.UUID.randomUUID().toString(), dir)) }
                            }
                        } else {
                            if (abs(dy) > minSwipePx) {
                                val dir = if (dy > 0) Direction.DOWN else Direction.UP
                                lastInput = System.currentTimeMillis() to dir
                                scope.launch { webSocketManager.sendMessage(Message.Input(java.util.UUID.randomUUID().toString(), dir)) }
                            }
                        }
                    }
                )
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(DarkGray).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("FREE INPUT", color = Amber, style = Typography.titleLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(if (connectionState is WebSocketManager.ConnectionState.Connected) SuccessGreen else FailureRed))
                        Spacer(Modifier.width(8.dp))
                        Text("CTRL HELD", color = SuccessGreen, style = Typography.labelSmall)
                    }
                }
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text("BACK", color = Amber, fontWeight = FontWeight.Bold)
                }
            }

            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SWIPE ANYWHERE TO SEND ARROWS", color = Color.Gray, style = Typography.titleMedium)
                    Spacer(modifier = Modifier.height(32.dp))
                    
                    val dir = lastInput?.second
                    if (dir != null) {
                        val arrowIconPath = "file:///android_asset/a/Stratagem_Arrow_${dir.name.lowercase().replaceFirstChar { it.uppercase() }}.svg"
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(arrowIconPath)
                                .crossfade(true)
                                .decoderFactory(coil.decode.SvgDecoder.Factory())
                                .build(),
                            contentDescription = dir.name,
                            modifier = Modifier.size(120.dp),
                            colorFilter = ColorFilter.tint(Amber.copy(alpha = flashAlpha))
                        )
                    } else {
                        Box(modifier = Modifier.size(120.dp))
                    }
                }
            }
        }
    }
}
