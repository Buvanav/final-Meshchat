package com.meshchat.mesh

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshchat.bluetooth.*
import com.meshchat.crypto.E2EEncryption
import com.meshchat.model.MeshPeer
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.security.KeyPair

class MeshViewModel : ViewModel() {

    private val TAG = "MeshViewModel"

    // ── Auth state ─────────────────────────────────────────────────────────
    private val _userId = MutableStateFlow<String?>(null)
    val userId: StateFlow<String?> = _userId

    private val _displayName = MutableStateFlow<String?>(null)
    val displayName: StateFlow<String?> = _displayName

    private val _photoUrl = MutableStateFlow<String?>(null)
    val photoUrl: StateFlow<String?> = _photoUrl

    // ── Encryption keys ───────────────────────────────────────────────────
    private var identityKeyPair: KeyPair? = null
    var myPublicKeyB64: String = ""
        private set

    // ── Mesh state ────────────────────────────────────────────────────────
    private val _peers = MutableStateFlow<List<MeshPeer>>(emptyList())
    val peers: StateFlow<List<MeshPeer>> = _peers

    private val _connectedCount = MutableStateFlow(0)
    val connectedCount: StateFlow<Int> = _connectedCount

    private val _nearbyCount = MutableStateFlow(0)
    val nearbyCount: StateFlow<Int> = _nearbyCount

    // The target peer for DMs (null = broadcast)
    private val _selectedRecipient = MutableStateFlow<MeshPeer?>(null)
    val selectedRecipient: StateFlow<MeshPeer?> = _selectedRecipient

    // BLE components (lazy-initialised after context available)
    private var relayEngine: RelayEngine? = null
    private var advertiser: BleAdvertiser? = null
    private var scanner: BleScanner? = null
    private var gattServer: GattServer? = null
    private var clientManager: GattClientManager? = null

    val chatMessages get() = relayEngine?.chatMessages ?: MutableStateFlow(emptyList())

    // ── Init ──────────────────────────────────────────────────────────────

    fun initKeys() {
        val kp = E2EEncryption.getOrCreateIdentityKeyPair()
        identityKeyPair = kp
        myPublicKeyB64 = E2EEncryption.exportPublicKey(kp)
        Log.d(TAG, "Identity key ready, pubKey=${myPublicKeyB64.take(20)}…")
    }

    fun setUser(uid: String, name: String, photo: String?) {
        _userId.value = uid
        _displayName.value = name
        _photoUrl.value = photo
    }

    fun setDisplayName(name: String) {
        _displayName.value = name
    }

    // ── Mesh startup / shutdown ───────────────────────────────────────────

    fun startMesh(context: Context) {
        val uid = _userId.value ?: return
        if (relayEngine != null) return // already started

        relayEngine = RelayEngine(
            getMyUserId = { uid },
            getMyPrivateKey = { identityKeyPair?.private },
            getPeerName = { peerId -> _peers.value.firstOrNull { it.userId == peerId }?.displayName },
            getClientManager = { clientManager }
        )

        clientManager = GattClientManager(
            context = context,
            onPeerIdentityRead = { address, identity ->
                val peer = MeshPeer(
                    deviceAddress = address,
                    userId = identity.userId,
                    displayName = identity.displayName,
                    publicKey = identity.publicKey,
                    isConnected = true
                )
                relayEngine?.addOrUpdatePeer(peer)
                updatePeerList()
                Log.d(TAG, "Peer identity: ${identity.displayName} @ $address")
            },
            onPeerConnected = { address ->
                relayEngine?.peers?.get(address)?.let { it.isConnected = true }
                updatePeerList()
                _connectedCount.value = clientManager?.getConnectedAddresses()?.size ?: 0
            },
            onPeerDisconnected = { address ->
                relayEngine?.removePeer(address)
                updatePeerList()
                _connectedCount.value = clientManager?.getConnectedAddresses()?.size ?: 0
            }
        )

        gattServer = GattServer(
            context = context,
            getIdentityJson = { buildIdentityJson() },
            onMessageReceived = { msg -> relayEngine?.onMessageReceived(msg) },
            onClientConnected = { address ->
                // Delay slightly to ensure GATT stabilizes before connecting back
                viewModelScope.launch {
                    kotlinx.coroutines.delay(500)
                    clientManager?.connectToDevice(address)
                }
            }
        )

        advertiser = BleAdvertiser(context)
        scanner = BleScanner(context) { address, rssi ->
            _nearbyCount.value = (_nearbyCount.value + 1).coerceAtMost(99)
            clientManager?.connectToDevice(address)
        }

        gattServer?.start()
        advertiser?.start()
        scanner?.start()
        Log.d(TAG, "Mesh started for $uid")
    }

    fun stopMesh() {
        advertiser?.stop()
        scanner?.stop()
        gattServer?.stop()
        clientManager?.disconnectAll()
        relayEngine = null
        clientManager = null
        _connectedCount.value = 0
        _nearbyCount.value = 0
        _peers.value = emptyList()
        Log.d(TAG, "Mesh stopped")
    }

    // ── Messaging ─────────────────────────────────────────────────────────

    fun sendMessage(body: String) {
        val uid = _userId.value ?: return
        val name = _displayName.value ?: return
        val recipient = _selectedRecipient.value

        relayEngine?.sendMessage(
            senderName = name,
            myUserId = uid,
            myPublicKeyB64 = myPublicKeyB64,
            body = body,
            recipientId = recipient?.userId,
            recipientPublicKeyB64 = recipient?.publicKey
        )
    }

    fun setRecipient(peer: MeshPeer?) {
        _selectedRecipient.value = peer
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private fun updatePeerList() {
        _peers.value = relayEngine?.getPeersStateFlow() ?: emptyList()
    }

    private fun buildIdentityJson(): String {
        return JSONObject().apply {
            put("userId", _userId.value ?: "")
            put("displayName", _displayName.value ?: "Unknown")
            put("publicKey", myPublicKeyB64)
        }.toString()
    }

    override fun onCleared() {
        super.onCleared()
        stopMesh()
    }
}
