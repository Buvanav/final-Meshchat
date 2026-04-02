package com.meshchat.mesh

import android.util.Log
import com.meshchat.bluetooth.BleConstants
import com.meshchat.bluetooth.GattClientManager
import com.meshchat.crypto.E2EEncryption
import com.meshchat.model.ChatMessage
import com.meshchat.model.MeshMessage
import com.meshchat.model.MeshPeer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.PrivateKey
import java.util.*

class RelayEngine(
    private val getMyUserId: () -> String,
    private val getMyPrivateKey: () -> PrivateKey?,
    private val getPeerName: (userId: String) -> String?,
    private val getClientManager: () -> GattClientManager?
) {
    private val TAG = "RelayEngine"

    // Dedup cache
    private val seenIds = LinkedList<String>()

    // Routing: userId → BLE device address
    private val routingTable = mutableMapOf<String, String>()

    // Connected peers (address → MeshPeer)
    val peers = mutableMapOf<String, MeshPeer>()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages

    fun setMessages(messages: List<ChatMessage>) {
        _chatMessages.value = messages
    }

    private val _incomingMessages = kotlinx.coroutines.flow.MutableSharedFlow<ChatMessage>(extraBufferCapacity = 1)
    val incomingMessages: kotlinx.coroutines.flow.SharedFlow<ChatMessage> = _incomingMessages

    // ─── Inbound ─────────────────────────────────────────────────────────────

    fun onMessageReceived(msg: MeshMessage) {
        if (isDuplicate(msg.id)) {
            Log.d(TAG, "DROP duplicate ${msg.id}")
            return
        }
        markSeen(msg.id)

        // Update routing: sender is reachable via whoever delivered this
        // (We don't know the exact hop here; the routing table is best-effort)
        routingTable[msg.senderId] = msg.senderId // placeholder; real routing in GattClientManager

        val myId = getMyUserId()
        val isForMe = msg.recipientId == null || msg.recipientId == myId

        if (isForMe) {
            deliverToUi(msg)
        }

        // Relay if TTL allows and it's not exclusively for us
        if (msg.ttl > 1) {
            relay(msg)
        } else {
            Log.d(TAG, "DROP TTL=0 ${msg.id}")
        }
    }

    private fun deliverToUi(msg: MeshMessage) {
        val myId = getMyUserId()
        val myPrivKey = getMyPrivateKey()

        val body = when {
            // Broadcast message — plaintext
            msg.recipientId == null -> msg.encryptedBody

            // DM addressed to us — decrypt
            msg.recipientId == myId && myPrivKey != null && msg.iv != null -> {
                try {
                    E2EEncryption.decrypt(
                        encryptedBodyB64 = msg.encryptedBody,
                        ephemeralPublicKeyB64 = msg.senderPublicKey,
                        ivB64 = msg.iv,
                        ourPrivateKey = myPrivKey
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Decryption failed for ${msg.id}", e)
                    "[Encrypted message — decryption failed]"
                }
            }

            else -> "[Encrypted message]"
        }

        val chat = ChatMessage(
            id = msg.id,
            senderId = msg.senderId,
            senderName = msg.senderName,
            body = body,
            timestamp = msg.timestamp,
            hopCount = msg.hopCount,
            isOwn = msg.senderId == myId,
            isDirect = msg.recipientId != null,
            recipientId = msg.recipientId,
            recipientName = msg.recipientId?.let { getPeerName(it) }
        )

        val current = _chatMessages.value.toMutableList()
        // Avoid duplicates in UI
        if (current.none { it.id == chat.id }) {
            current.add(chat)
            current.sortBy { it.timestamp }
            _chatMessages.value = current
            _incomingMessages.tryEmit(chat)
        }
    }

    private fun relay(msg: MeshMessage) {
        val relayed = msg.copy(ttl = msg.ttl - 1, hopCount = msg.hopCount + 1)
        val clientManager = getClientManager() ?: return

        // Flood to all connected peers except the one we received it from
        clientManager.getConnectedAddresses().forEach { address ->
            Log.d(TAG, "RELAY ${msg.id} TTL=${relayed.ttl} → $address")
            clientManager.sendMessage(address, relayed)
        }
    }

    // ─── Outbound ────────────────────────────────────────────────────────────

    /**
     * Send a broadcast (plaintext) or DM (E2E encrypted) message.
     * Returns the created MeshMessage so the caller can add it to the UI.
     */
    fun sendMessage(
        senderName: String,
        myUserId: String,
        myPublicKeyB64: String,
        body: String,
        recipientId: String?,
        recipientPublicKeyB64: String?
    ): MeshMessage {
        val (encryptedBody, ephemeralPub, iv) = if (recipientId != null && recipientPublicKeyB64 != null) {
            // DM: encrypt for recipient
            val (enc, pub, iv) = E2EEncryption.encrypt(body, recipientPublicKeyB64)
            Triple(enc, pub, iv)
        } else {
            // Broadcast: plain
            Triple(body, myPublicKeyB64, null)
        }

        val msg = MeshMessage(
            senderId = myUserId,
            senderName = senderName,
            senderPublicKey = ephemeralPub,
            recipientId = recipientId,
            encryptedBody = encryptedBody,
            encryptedAesKey = null,
            iv = iv,
            ttl = BleConstants.DEFAULT_TTL,
            hopCount = 0
        )

        markSeen(msg.id)

        // Flood to all peers
        val clientManager = getClientManager()
        clientManager?.getConnectedAddresses()?.forEach { address ->
            clientManager.sendMessage(address, msg)
        }

        // Show in own UI
        val chat = ChatMessage(
            id = msg.id,
            senderId = myUserId,
            senderName = senderName,
            body = body,
            timestamp = msg.timestamp,
            hopCount = 0,
            isOwn = true,
            isDirect = recipientId != null,
            recipientId = recipientId,
            recipientName = recipientId?.let { getPeerName(it) }
        )
        val current = _chatMessages.value.toMutableList()
        current.add(chat)
        _chatMessages.value = current

        return msg
    }

    // ─── Peer management ─────────────────────────────────────────────────────

    fun addOrUpdatePeer(peer: MeshPeer) {
        peers[peer.deviceAddress] = peer
        routingTable[peer.userId] = peer.deviceAddress
    }

    fun removePeer(address: String) {
        val peer = peers.remove(address)
        peer?.let { routingTable.remove(it.userId) }
    }

    fun getPeersStateFlow(): List<MeshPeer> = peers.values.toList()

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private fun isDuplicate(id: String) = seenIds.contains(id)

    private fun markSeen(id: String) {
        if (seenIds.size >= BleConstants.SEEN_CACHE_SIZE) seenIds.removeFirst()
        seenIds.add(id)
    }
}
