package com.meshchat.ui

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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: MeshViewModel, onSignOut: () -> Unit) {
    val chatMessages by viewModel.chatMessages.collectAsState(initial = emptyList())
    val peers by viewModel.peers.collectAsState()
    val connectedCount by viewModel.connectedCount.collectAsState()
    val nearbyCount by viewModel.nearbyCount.collectAsState()
    val myUserId by viewModel.userId.collectAsState()
    val displayName by viewModel.displayName.collectAsState()
    val photoUrl by viewModel.photoUrl.collectAsState()
    val selectedRecipient by viewModel.selectedRecipient.collectAsState()

    var messageText by remember { mutableStateOf("") }
    var showPeerSheet by remember { mutableStateOf(false) }
    var showProfileMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current

    // Auto-scroll to latest message
    LaunchedEffect(chatMessages.size) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.size - 1)
        }
    }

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
                        // Profile avatar / menu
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

                // Status bar
                PeerStatusBar(
                    nearbyCount = nearbyCount,
                    connectedCount = connectedCount,
                    onClick = { showPeerSheet = true }
                )

                // DM recipient banner
                AnimatedVisibility(visible = selectedRecipient != null) {
                    selectedRecipient?.let { peer ->
                        RecipientBanner(peer = peer, onClear = { viewModel.setRecipient(null) })
                    }
                }
            }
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
                isDm = selectedRecipient != null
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
            if (chatMessages.isEmpty()) {
                item {
                    EmptyMeshHint()
                }
            }
            items(chatMessages, key = { it.id }) { msg ->
                MessageBubble(
                    message = msg,
                    myUserId = myUserId ?: "",
                    onLongPress = {
                        // On long press a peer message, set them as DM recipient
                        if (!msg.isOwn) {
                            val peer = peers.firstOrNull { it.userId == msg.senderId }
                            peer?.let { viewModel.setRecipient(it) }
                        }
                    }
                )
            }
        }
    }

    // Peer bottom sheet
    if (showPeerSheet) {
        PeerListSheet(
            peers = peers,
            selectedRecipient = selectedRecipient,
            onSelectPeer = { peer ->
                viewModel.setRecipient(if (selectedRecipient?.userId == peer.userId) null else peer)
                showPeerSheet = false
            },
            onBroadcast = {
                viewModel.setRecipient(null)
                showPeerSheet = false
            },
            onDismiss = { showPeerSheet = false }
        )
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
fun RecipientBanner(peer: MeshPeer, onClear: () -> Unit) {
    Surface(color = MeshEncryptedBadge.copy(alpha = 0.15f)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MeshEncryptedBadge)
            Text(
                text = "E2E encrypted DM → ${peer.displayName}",
                fontSize = 13.sp,
                color = MeshEncryptedBadge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClear, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Cancel DM", modifier = Modifier.size(16.dp), tint = MeshEncryptedBadge)
            }
        }
    }
}

@Composable
fun MessageBubble(message: ChatMessage, myUserId: String, onLongPress: () -> Unit) {
    val isOwn = message.isOwn
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeStr = timeFormat.format(Date(message.timestamp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isOwn) Arrangement.End else Arrangement.Start
    ) {
        if (!isOwn) {
            // Avatar
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .align(Alignment.Bottom),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = message.senderName.take(2).uppercase(),
                    fontSize = 11.sp,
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
                color = if (isOwn) MeshBubbleOwn else MeshBubblePeer,
                modifier = Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = onLongPress
                )
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    // DM recipient label
                    if (message.isDirect && !isOwn) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Icon(Icons.Default.Lock, null, modifier = Modifier.size(10.dp), tint = MeshEncryptedBadge)
                            Text("Private", fontSize = 10.sp, color = MeshEncryptedBadge, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (message.isDirect && isOwn && message.recipientName != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(bottom = 4.dp)
                        ) {
                            Icon(Icons.Default.Lock, null, modifier = Modifier.size(10.dp), tint = MeshEncryptedBadge)
                            Text("To: ${message.recipientName}", fontSize = 10.sp, color = MeshEncryptedBadge, fontWeight = FontWeight.Medium)
                        }
                    }

                    Text(
                        text = message.body,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeerListSheet(
    peers: List<MeshPeer>,
    selectedRecipient: MeshPeer?,
    onSelectPeer: (MeshPeer) -> Unit,
    onBroadcast: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = "Send To",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onBackground
            )

            // Broadcast option
            ListItem(
                headlineContent = { Text("Everyone (Broadcast)", fontWeight = FontWeight.Medium) },
                supportingContent = { Text("Unencrypted — all peers can read") },
                leadingContent = {
                    Icon(Icons.Default.Hub, null, tint = MaterialTheme.colorScheme.primary)
                },
                trailingContent = {
                    if (selectedRecipient == null) Icon(Icons.Default.CheckCircle, null, tint = MeshSecondary)
                },
                modifier = Modifier.clickable(onClick = onBroadcast)
            )

            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)))

            if (peers.isEmpty()) {
                Text(
                    text = "No peers found yet. Make sure nearby devices have MeshChat open.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.padding(20.dp),
                    lineHeight = 18.sp
                )
            } else {
                peers.forEach { peer ->
                    ListItem(
                        headlineContent = {
                            Text(peer.displayName, fontWeight = FontWeight.Medium)
                        },
                        supportingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Lock, null, modifier = Modifier.size(10.dp), tint = MeshEncryptedBadge)
                                Text("E2E Encrypted DM", fontSize = 11.sp, color = MeshEncryptedBadge)
                            }
                        },
                        leadingContent = {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    peer.displayName.take(2).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        trailingContent = {
                            if (selectedRecipient?.userId == peer.userId) {
                                Icon(Icons.Default.CheckCircle, null, tint = MeshEncryptedBadge)
                            }
                        },
                        modifier = Modifier.clickable { onSelectPeer(peer) }
                    )
                }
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
                Icons.Default.Hub,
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
                text = "Once another device running MeshChat is nearby, you'll be connected automatically.\n\nTap the peer bar to send a private encrypted message to a specific person.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.3f),
                lineHeight = 18.sp,
                modifier = Modifier.widthIn(max = 280.dp)
            )
        }
    }
}
