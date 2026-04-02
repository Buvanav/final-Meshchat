package com.meshchat.ui

import androidx.compose.material.icons.automirrored.filled.*
import com.meshchat.bluetooth.BleConstants

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.meshchat.mesh.MeshViewModel
import com.meshchat.model.ChatMessage
import com.meshchat.model.MeshPeer
import com.meshchat.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

enum class ChatViewState {
    LIST,
    DETAIL
}

@Composable
fun ChatScreen(viewModel: MeshViewModel, onSignOut: () -> Unit) {
    var viewState by remember { mutableStateOf(ChatViewState.LIST) }

    BackHandler(enabled = viewState == ChatViewState.DETAIL) {
        viewState = ChatViewState.LIST
    }

    Crossfade(targetState = viewState, label = "ChatViewTransition") { state ->
        when (state) {
            ChatViewState.LIST -> {
                ChatListScreen(
                    viewModel = viewModel,
                    onSignOut = onSignOut,
                    onSelectBroadcast = {
                        viewModel.setRecipient(null)
                        viewState = ChatViewState.DETAIL
                    },
                    onSelectPeer = { peer ->
                        viewModel.setRecipient(peer)
                        viewState = ChatViewState.DETAIL
                    }
                )
            }
            ChatViewState.DETAIL -> {
                ConversationScreen(
                    viewModel = viewModel,
                    onBack = {
                        viewState = ChatViewState.LIST
                    }
                )
            }
        }
    }
}

@Composable
fun SosConfirmationDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send SOS?") },
        text = { Text("This will broadcast an emergency alert to all mesh peers nearby. Use only in real emergencies.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
            ) {
                Text("SEND SOS", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    viewModel: MeshViewModel,
    onSignOut: () -> Unit,
    onSelectBroadcast: () -> Unit,
    onSelectPeer: (MeshPeer) -> Unit
) {
    val chatMessages by viewModel.chatMessages.collectAsState(initial = emptyList())
    val peers by viewModel.peers.collectAsState()
    val connectedCount by viewModel.connectedCount.collectAsState()
    val nearbyCount by viewModel.nearbyCount.collectAsState()
    val photoUrl by viewModel.photoUrl.collectAsState()
    val displayName by viewModel.displayName.collectAsState()
    val myUserId by viewModel.userId.collectAsState()
    val isSharingLocation by viewModel.isSharingLocation.collectAsState()

    var showProfileMenu by remember { mutableStateOf(false) }
    var showSosDialog by remember { mutableStateOf(false) }
    var showClearChatConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current

    if (showSosDialog) {
        SosConfirmationDialog(
            onConfirm = {
                viewModel.sendMessage(BleConstants.SOS_PREFIX)
                showSosDialog = false
            },
            onDismiss = { showSosDialog = false }
        )
    }

    if (showClearChatConfirm) {
        ClearChatDialog(
            onConfirm = {
                viewModel.clearChat(context)
                showClearChatConfirm = false
            },
            onDismiss = { showClearChatConfirm = false }
        )
    }

    // Computations
    val broadcastMessages = chatMessages.filter { !it.isDirect }
    val latestBroadcastMessage = broadcastMessages.maxByOrNull { it.timestamp }

    // Unique peers map
    val dmPeersMap = mutableMapOf<String, Pair<MeshPeer?, ChatMessage?>>()
    
    // Discovered current peers
    peers.forEach { peer ->
        dmPeersMap[peer.userId] = peer to null
    }

    // Historical DMs
    chatMessages.filter { it.isDirect }.forEach { msg ->
        val otherUserId = if (msg.isOwn) msg.recipientId else msg.senderId
        if (otherUserId != null) {
            val existingPeer = peers.firstOrNull { it.userId == otherUserId }
            val currentPair = dmPeersMap[otherUserId]
            val currentMsg = currentPair?.second
            if (currentMsg == null || msg.timestamp > currentMsg.timestamp) {
                // Keep the existing MeshPeer instance if available to preserve connectivity state
                val finalPeer = existingPeer ?: currentPair?.first ?: MeshPeer(
                    deviceAddress = "",
                    userId = otherUserId,
                    displayName = (if (msg.isOwn) msg.recipientName else msg.senderName) ?: "Unknown",
                    publicKey = "",
                    isConnected = false
                )
                // Use the latest display name if the explicit peer object is not in the live 'peers' list
                dmPeersMap[otherUserId] = finalPeer to msg
            }
        }
    }

    val sortedPeers = dmPeersMap.values.sortedByDescending { it.second?.timestamp ?: 0L }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "MeshChat",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Mesh active — scanning for peers",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { 
                            if (!isSharingLocation) {
                                android.widget.Toast.makeText(context, "Scanning for GPS...", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            viewModel.toggleLocationSharing(context) 
                        }) {
                            Icon(
                                Icons.Default.LocationOn,
                                contentDescription = "Share Location",
                                tint = if (isSharingLocation) MeshSecondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            )
                        }
                        IconButton(onClick = { showSosDialog = true }) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "SOS",
                                tint = Color.Red
                            )
                        }
                        Box {
                            IconButton(onClick = { showProfileMenu = true }) {
                                if (photoUrl != null) {
                                    AsyncImage(
                                        model = photoUrl,
                                        contentDescription = "Profile",
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Icon(Icons.Default.AccountCircle, contentDescription = "Profile")
                                }
                            }
                            DropdownMenu(
                                expanded = showProfileMenu,
                                onDismissRequest = { showProfileMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(displayName ?: "Profile") },
                                    leadingIcon = { Icon(Icons.Default.Person, null) },
                                    onClick = { showProfileMenu = false }
                                )
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)))
                                DropdownMenuItem(
                                    text = { Text("Clear Chat History") },
                                    leadingIcon = { Icon(Icons.Default.DeleteSweep, null) },
                                    onClick = {
                                        showProfileMenu = false
                                        showClearChatConfirm = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sign Out") },
                                    leadingIcon = { Icon(Icons.Default.ExitToApp, null) },
                                    onClick = {
                                        showProfileMenu = false
                                        onSignOut()
                                    }
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
                PeerStatusBar(
                    nearbyCount = nearbyCount,
                    connectedCount = connectedCount,
                    onClick = { /* No longer open sheet; shows in list */ }
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            // Broadcast Chat
            item {
                val sub = latestBroadcastMessage?.body
                val subText = when {
                    sub?.startsWith(BleConstants.SOS_PREFIX) == true -> "🚨 SOS ALERT"
                    sub?.startsWith("##LOC:") == true -> "📍 Location Ping"
                    else -> sub ?: "Tap to message everyone nearby"
                }
                ChatItem(
                    title = "Mesh Broadcast",
                    subtitle = subText,
                    timestamp = latestBroadcastMessage?.timestamp,
                    isBroadcast = true,
                    isConnected = connectedCount > 0,
                    onClick = onSelectBroadcast
                )
                HorizontalDivider(modifier = Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
            }

            // DMs
            if (sortedPeers.isEmpty()) {
                item {
                    EmptyMeshHint()
                }
            } else {
                items(sortedPeers.size) { index ->
                    val pair = sortedPeers[index]
                    val peer = pair.first
                    val latestMsg = pair.second
                    
                    if (peer != null) {
                        val sub = latestMsg?.body
                        val subText = when {
                            sub?.startsWith(BleConstants.SOS_PREFIX) == true -> "🚨 SOS ALERT"
                            sub?.startsWith("##LOC:") == true -> "📍 Location Ping"
                            else -> sub ?: "No messages yet"
                        }
                        ChatItem(
                            title = peer.displayName,
                            subtitle = subText,
                            timestamp = latestMsg?.timestamp,
                            isBroadcast = false,
                            isConnected = peer.isConnected,
                            onClick = { onSelectPeer(peer) }
                        )
                        HorizontalDivider(modifier = Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationScreen(
    viewModel: MeshViewModel,
    onBack: () -> Unit
) {
    val chatMessages by viewModel.chatMessages.collectAsState(initial = emptyList())
    val myUserId by viewModel.userId.collectAsState()
    val selectedRecipient by viewModel.selectedRecipient.collectAsState()
    val myLocation by viewModel.myLocation.collectAsState()

    var messageText by remember { mutableStateOf("") }
    var showSosDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showClearChatConfirm by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current

    if (showSosDialog) {
        SosConfirmationDialog(
            onConfirm = {
                viewModel.sendMessage(BleConstants.SOS_PREFIX)
                showSosDialog = false
            },
            onDismiss = { showSosDialog = false }
        )
    }

    if (showClearChatConfirm) {
        ClearChatDialog(
            onConfirm = {
                viewModel.clearChat(context)
                showClearChatConfirm = false
            },
            onDismiss = { showClearChatConfirm = false }
        )
    }


    val isDm = selectedRecipient != null
    val targetUserId = selectedRecipient?.userId

    // Filter messages for current chat
    val filteredMessages = if (isDm) {
        chatMessages.filter { it.isDirect && (it.senderId == targetUserId || it.recipientId == targetUserId) }
    } else {
        chatMessages.filter { !it.isDirect }
    }

    LaunchedEffect(filteredMessages.size) {
        if (filteredMessages.isNotEmpty()) {
            listState.animateScrollToItem(filteredMessages.size - 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (isDm) selectedRecipient?.displayName ?: "Unknown" else "Mesh Broadcast",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isDm) {
                                val connected = selectedRecipient?.isConnected == true
                                if (connected) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MeshSecondary)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = if (connected) "Connected" else "Not found nearby",
                                    fontSize = 12.sp,
                                    color = if (connected) MeshSecondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            } else {
                                Text(
                                    text = "Everyone nearby",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSosDialog = true }) {
                        Icon(Icons.Default.Warning, contentDescription = "SOS", tint = Color.Red)
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, "More")
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Clear Chat History") },
                                onClick = {
                                    showMenu = false
                                    showClearChatConfirm = true
                                },
                                leadingIcon = { Icon(Icons.Default.DeleteSweep, null) }
                            )
                        }
                    }
                    if (isDm) {
                        Icon(Icons.Default.Lock, contentDescription = "Encrypted", tint = MeshEncryptedBadge, modifier = Modifier.padding(end = 16.dp))
                    } else {
                        Icon(Icons.Default.Hub, contentDescription = "Broadcast", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.padding(end = 16.dp))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            MessageInputBar(
                text = messageText,
                onTextChange = { messageText = it },
                onSend = {
                    val trimmed = messageText.trim()
                    if (trimmed.isNotEmpty()) {
                        viewModel.sendMessage(trimmed)
                        messageText = ""
                        keyboard?.hide()
                    }
                },
                isDm = isDm
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            if (filteredMessages.isEmpty()) {
                item {
                    EmptyConversationHint(isDm)
                }
            }
            items(filteredMessages, key = { it.id }) { msg ->
                MessageBubble(
                    message = msg,
                    myUserId = myUserId ?: "",
                    myLocation = myLocation
                )
            }
        }
    }
}

@Composable
fun ChatItem(
    title: String,
    subtitle: String,
    timestamp: Long?,
    isBroadcast: Boolean,
    isConnected: Boolean,
    onClick: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeStr = timestamp?.let { timeFormat.format(Date(it)) } ?: ""
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Avatar
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (isBroadcast) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (isBroadcast) {
                Icon(Icons.Default.CellTower, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            } else {
                Text(
                    text = title.take(2).uppercase(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            
            // Online badge
            if (!isBroadcast && isConnected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = (-2).dp, y = (-2).dp)
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(MeshSecondary)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                )
            }
        }
        
        Spacer(Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (timeStr.isNotEmpty()) {
                    Text(
                        text = timeStr,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isBroadcast) {
                    Icon(Icons.Default.Lock, null, modifier = Modifier.size(12.dp).padding(end = 4.dp), tint = MeshEncryptedBadge)
                }
                Text(
                    text = subtitle,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ─── Sub-components ────────────────────────────────────────────────────────────

@Composable
fun PeerStatusBar(nearbyCount: Int, connectedCount: Int, onClick: () -> Unit) {
    Surface(
        color = MeshPrimary.copy(alpha = 0.15f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (connectedCount > 0) MeshSecondary else Color(0xFFF59E0B))
            )
            Text(
                text = "$nearbyCount devices nearby · $connectedCount connected",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Default.People,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
fun MessageBubble(message: ChatMessage, myUserId: String, myLocation: Pair<Double, Double>?) {
    val isOwn = message.isOwn
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeStr = timeFormat.format(Date(message.timestamp))

    val bodyText = remember(message.body, myLocation) {
        if (message.body.startsWith("##LOC:") && message.body.endsWith("##")) {
            val parsed = message.body.removeSurrounding("##LOC:", "##").split(",")
            if (parsed.size >= 2 && !isOwn) {
                if (myLocation != null) {
                    val peerLat = parsed[0].toDoubleOrNull() ?: 0.0
                    val peerLon = parsed[1].toDoubleOrNull() ?: 0.0
                    com.meshchat.util.LocationUtils.formatLocationString(message.senderName, myLocation.first, myLocation.second, peerLat, peerLon)
                } else {
                    "📍 Location shared by ${message.senderName}\n(Waiting for your GPS lock...)"
                }
            } else if (isOwn && parsed.size >= 2) {
                "📍 Broadcasting Location: ${parsed[0].take(7)}, ${parsed[1].take(7)}"
            } else {
                "📍 Location Ping"
            }
        } else if (message.body.startsWith(BleConstants.SOS_PREFIX)) {
            "🚨 EMERGENCY SOS\nUser is requesting immediate assistance!"
        } else {
            message.body
        }
    }

    val isSos = message.body.startsWith(BleConstants.SOS_PREFIX)
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start
    ) {
        if (!isOwn) {
            // Avatar
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .align(Alignment.Bottom),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = message.senderName.take(2).uppercase(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(6.dp))
        }

        Column(
            modifier = Modifier.widthIn(max = 280.dp),
            horizontalAlignment = if (isOwn) Alignment.End else Alignment.Start
        ) {
            if (!isOwn) {
                Text(
                    text = message.senderName,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (isOwn) 16.dp else 4.dp,
                    bottomEnd = if (isOwn) 4.dp else 16.dp
                ),
                color = when {
                    isSos -> Color.Red
                    isOwn -> MeshBubbleOwn
                    else -> MeshBubblePeer
                }
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = bodyText,
                        fontSize = 15.sp,
                        color = Color.White,
                        lineHeight = 20.sp
                    )

                    Spacer(Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        if (message.hopCount > 0) {
                            Text(
                                text = "↻${message.hopCount}",
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.5f)
                            )
                        }
                        Text(
                            text = timeStr,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.5f)
                        )
                        if (isOwn) {
                            Icon(Icons.Default.DoneAll, null, modifier = Modifier.size(12.dp), tint = Color.White.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MessageInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    isDm: Boolean
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = {
                    Text(
                        if (isDm) "Encrypted message…" else "Message the mesh…",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    )
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = if (isDm) MeshEncryptedBadge else MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )

            FloatingActionButton(
                onClick = onSend,
                modifier = Modifier.size(48.dp),
                containerColor = if (isDm) MeshEncryptedBadge else MaterialTheme.colorScheme.primary,
                elevation = FloatingActionButtonDefaults.elevation(0.dp)
            ) {
                Icon(
                    if (isDm) Icons.Default.Lock else Icons.Default.Send,
                    contentDescription = "Send",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun EmptyMeshHint() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Default.People,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)
            )
            Text(
                text = "No peers found yet",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
            )
            Text(
                text = "Once another device running MeshChat is nearby, you'll be connected automatically and they will appear here.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.3f),
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 280.dp)
            )
        }
    }
}

@Composable
fun EmptyConversationHint(isDm: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                if (isDm) Icons.Default.Lock else Icons.Default.Hub,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.2f)
            )
            Text(
                text = "No messages yet",
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f)
            )
            Text(
                text = if (isDm) "Send an end-to-end encrypted message." else "Messages sent here are visible to everyone nearby.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.3f),
                textAlign = TextAlign.Center
            )
        }
    }
}
@Composable
fun ClearChatDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear Chat History?") },
        text = { Text("This will permanently delete ALL messages from your device. This action cannot be undone.") },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("CLEAR ALL", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
