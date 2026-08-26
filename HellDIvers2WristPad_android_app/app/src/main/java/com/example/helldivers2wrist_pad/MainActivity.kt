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
import androidx.compose.material.icons.filled.Check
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
                                scope.launch {
                                    webSocketManager.sendMessage(Message.ModeEnter(UUID.randomUUID().toString()))
                                    viewModel.startSession()
                                    currentScreen = Screen.STRATAGEM_MODULE
                                }
                            }
                            else -> Toast.makeText(context, "MODULE OFFLINE - COMING SOON", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                Screen.LOADOUT_SELECT -> LoadoutSelectionScreen(
                    viewModel = viewModel,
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
                    onExit = {
                        scope.launch {
                            webSocketManager.sendMessage(Message.ModeExit(UUID.randomUUID().toString()))
                            currentScreen = Screen.MAIN
                        }
                    }
                )
            }
        }
    }
}

enum class Screen { MAIN, LOADOUT_SELECT, STRATAGEM_MODULE }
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
fun LoadoutSelectionScreen(viewModel: StratagemViewModel, onStart: () -> Unit, onBack: () -> Unit) {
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
fun StratagemModule(viewModel: StratagemViewModel, webSocketManager: WebSocketManager, onExit: () -> Unit) {
    val allStratagems by viewModel.allStratagems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val buffer by viewModel.inputBuffer.collectAsState()
    val cooldowns by viewModel.cooldowns.collectAsState()
    val remainingUses by viewModel.remainingUses.collectAsState()
    val isRearming by viewModel.isRearming.collectAsState()
    val isSuccess by viewModel.isSuccess.collectAsState()
    val isFailure by viewModel.isFailure.collectAsState()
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

    val density = LocalDensity.current
    val minSwipePx = with(density) { 80.dp.toPx() }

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
                // Feature 6: EXIT button
                Button(
                    onClick = onExit,
                    colors = ButtonDefaults.buttonColors(containerColor = FailureRed),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text("EXIT", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            // Stratagem Grid (Non-scrollable, fits to screen, Static Positions)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            ) {
                // Adaptive columns based on full loadout count to keep grid FIXED
                val columnCount = if (activeLoadout.size > 12) 3 else 2
                val rowCount = (activeLoadout.size + columnCount - 1) / columnCount
                
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (i in 0 until rowCount) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            for (j in 0 until columnCount) {
                                val index = i * columnCount + j
                                Box(modifier = Modifier.weight(1f)) {
                                    if (index < activeLoadout.size) {
                                        val stratagem = activeLoadout[index]
                                        val cooldownEndTime = cooldowns[stratagem.id] ?: 0L
                                        val timeLeftMs = cooldownEndTime - currentTime
                                        val isOnCooldown = timeLeftMs > 0
                                        
                                        // Eagle specific logic for greying out and rearm
                                        val isEagle = stratagem.category == "Eagle Strikes"
                                        val currentUses = remainingUses[stratagem.id] ?: 0
                                        val isOutOfUses = isEagle && stratagem.name != "Eagle Rearm" && currentUses == 0
                                        
                                        // Rearm is greyed out if NO eagles have been used
                                        val noEaglesUsed = isEagle && stratagem.name == "Eagle Rearm" && run {
                                            val eagleStrats = activeLoadout.filter { it.category == "Eagle Strikes" && it.name != "Eagle Rearm" }
                                            eagleStrats.all { e -> (remainingUses[e.id] ?: 0) == (e.uses?.toIntOrNull() ?: 0) }
                                        }

                                        // Total greying out if out of uses or rearm unavailable
                                        val isGloballyDisabled = isOutOfUses || noEaglesUsed || isRearming

                                        // Calculate progress (0.0 to 1.0)
                                        val totalCooldownSec = if (isRearming && isEagle) 120L 
                                                             else if (isEagle && stratagem.name != "Eagle Rearm") 15L
                                                             else stratagem.cooldown?.filter { it.isDigit() }?.toLongOrNull() ?: 1L
                                        
                                        val progress = if (isOnCooldown) (timeLeftMs.toFloat() / (totalCooldownSec * 1000f)) else 0f

                                        StratagemRow(
                                            stratagem = stratagem,
                                            currentBuffer = buffer,
                                            isOnCooldown = isOnCooldown || isGloballyDisabled,
                                            cooldownSeconds = (timeLeftMs / 1000).toInt(),
                                            cooldownProgress = progress,
                                            isCompact = activeLoadout.size > 10,
                                            usesLeft = if (isEagle && stratagem.name != "Eagle Rearm") currentUses else null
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
fun StratagemRow(
    stratagem: Stratagem, 
    currentBuffer: List<Direction>, 
    isOnCooldown: Boolean = false,
    cooldownSeconds: Int = 0,
    cooldownProgress: Float = 0f,
    isCompact: Boolean = false,
    usesLeft: Int? = null
) {
    val isCandidate = !isOnCooldown && stratagem.sequence.take(currentBuffer.size) == currentBuffer
    val isCompleted = !isOnCooldown && stratagem.sequence == currentBuffer
    val backgroundColor = when {
        isCompleted -> SuccessGreen.copy(alpha = 0.2f)
        isOnCooldown -> Color.Black.copy(alpha = 0.4f)
        isCandidate -> DarkGray.copy(alpha = 0.6f)
        else -> Color.Transparent
    }
    // High opacity for active candidates OR items on cooldown (to show progress clearly)
    val contentAlpha = if (isCandidate || isOnCooldown) 1f else 0.4f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .border(1.dp, if (isCandidate) Amber.copy(alpha = 0.5f) else Color.Transparent)
    ) {
        // Cooldown Progress Bar (Background fill)
        if (isOnCooldown && cooldownProgress > 0) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(cooldownProgress)
                    .background(Amber.copy(alpha = 0.15f))
                    .align(Alignment.CenterStart)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isCompact) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(stratagem.iconPath)
                        .crossfade(true)
                        .decoderFactory(coil.decode.SvgDecoder.Factory())
                        .build(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .background(Amber.copy(alpha = 0.1f * contentAlpha))
                        .border(1.dp, Amber.copy(alpha = 0.3f * contentAlpha)),
                    contentScale = ContentScale.Fit,
                    colorFilter = if (isOnCooldown || !isCandidate) ColorFilter.tint(Color.Gray) else null
                )
                
                if (isOnCooldown && cooldownSeconds > 0) {
                    Text(
                        text = "${cooldownSeconds}S",
                        color = Color.White,
                        style = Typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isCompact) 10.sp else 14.sp,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 2.dp)
                    )
                }

                // Remaining uses indicator for Eagle stratagems
                if (usesLeft != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .background(if (usesLeft > 0) MilitaryYellow else Color.DarkGray)
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "x$usesLeft",
                            color = Color.Black,
                            fontWeight = FontWeight.Black,
                            fontSize = if (isCompact) 8.sp else 10.sp
                        )
                    }
                }
            }
            
            Spacer(Modifier.width(if (isCompact) 4.dp else 8.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stratagem.name.uppercase(), 
                    color = if (isCandidate && !isOnCooldown) Amber else Color.Gray, 
                    style = Typography.bodyMedium, 
                    fontWeight = FontWeight.ExtraBold, 
                    maxLines = 1,
                    fontSize = if (isCompact) 9.sp else 12.sp
                )
                Row(modifier = Modifier.padding(top = 1.dp)) {
                    stratagem.sequence.forEachIndexed { index, dir ->
                        val isDirMatched = !isOnCooldown && index < currentBuffer.size && isCandidate
                        val arrowIconPath = "file:///android_asset/a/Stratagem_Arrow_${dir.name.lowercase().replaceFirstChar { it.uppercase() }}.svg"
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(arrowIconPath)
                                .crossfade(true)
                                .decoderFactory(coil.decode.SvgDecoder.Factory())
                                .build(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(if (isCompact) 14.dp else 20.dp)
                                .padding(end = 1.dp),
                            colorFilter = ColorFilter.tint(if (isDirMatched) Color.White else if (isCandidate && !isOnCooldown) Amber.copy(alpha = 0.4f) else Color.Gray.copy(alpha = 0.4f))
                        )
                    }
                }
            }
        }
    }
}
