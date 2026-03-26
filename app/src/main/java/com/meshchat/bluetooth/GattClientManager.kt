package com.meshchat.bluetooth

import android.bluetooth.*
import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.meshchat.model.MeshMessage
import com.meshchat.model.MeshPeer
import kotlinx.coroutines.*
import org.json.JSONObject

data class PeerIdentity(
    val userId: String,
    val displayName: String,
    val publicKey: String
)

class GattClientManager(
    private val context: Context,
    private val onPeerIdentityRead: (address: String, identity: PeerIdentity) -> Unit,
    private val onPeerConnected: (address: String) -> Unit,
    private val onPeerDisconnected: (address: String) -> Unit
) {
    private val TAG = "GattClientManager"
    private val gson = Gson()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // address → BluetoothGatt
    private val connections = mutableMapOf<String, BluetoothGatt>()

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    fun connectToDevice(address: String) {
        if (connections.containsKey(address)) return

        val adapter = bluetoothManager.adapter ?: return
        val device = try { adapter.getRemoteDevice(address) } catch (e: Exception) { return }

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> {
                        Log.d(TAG, "Connected to $address")
                        connections[address] = gatt
                        onPeerConnected(address)
                        try { 
                            gatt.requestMtu(BleConstants.MAX_PAYLOAD_BYTES) 
                        } catch (e: SecurityException) { 
                            Log.e(TAG, "requestMtu failed", e) 
                        }
                        
                        // Fallback: If onMtuChanged doesn't fire (e.g., MTU was already negotiated),
                        // ensure we still discover services.
                        scope.launch {
                            delay(500)
                            try { gatt.discoverServices() } catch (e: Exception) {}
                        }
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        Log.d(TAG, "Disconnected from $address")
                        connections.remove(address)
                        onPeerDisconnected(address)
                        try { gatt.close() } catch (e: SecurityException) {}
                    }
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                super.onMtuChanged(gatt, mtu, status)
                Log.d(TAG, "MTU changed to $mtu")
                try {
                    gatt.discoverServices()
                } catch (e: SecurityException) {
                    Log.e(TAG, "discoverServices failed", e)
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    readIdentity(gatt, address)
                }
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) {
                if (characteristic.uuid == BleConstants.IDENTITY_CHAR_UUID && status == BluetoothGatt.GATT_SUCCESS) {
                    try {
                        val json = String(value, Charsets.UTF_8)
                        val obj = JSONObject(json)
                        val identity = PeerIdentity(
                            userId = obj.getString("userId"),
                            displayName = obj.getString("displayName"),
                            publicKey = obj.getString("publicKey")
                        )
                        onPeerIdentityRead(address, identity)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to parse identity from $address", e)
                    }
                }
            }

            // Legacy API for older devices
            @Deprecated("Deprecated in Java")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                @Suppress("DEPRECATION")
                onCharacteristicRead(gatt, characteristic, characteristic.value ?: ByteArray(0), status)
            }
        }

        try {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            Log.e(TAG, "connectGatt failed", e)
        }
    }

    private fun readIdentity(gatt: BluetoothGatt, address: String) {
        val service = gatt.getService(BleConstants.SERVICE_UUID) ?: return
        val char = service.getCharacteristic(BleConstants.IDENTITY_CHAR_UUID) ?: return
        try { gatt.readCharacteristic(char) } catch (e: SecurityException) { Log.e(TAG, "readCharacteristic failed", e) }
    }

    /** Send a MeshMessage JSON to a peer in chunks (BLE MTU limit). */
    fun sendMessage(address: String, message: MeshMessage) {
        val gatt = connections[address] ?: return
        val service = gatt.getService(BleConstants.SERVICE_UUID) ?: return
        val char = service.getCharacteristic(BleConstants.MESSAGE_CHAR_UUID) ?: return

        scope.launch {
            val json = gson.toJson(message)
            val chunks = json.chunked(BleConstants.MAX_PAYLOAD_BYTES - 10)

            sendChunk(gatt, char, "BEGIN:${chunks.first()}")
            for (i in 1 until chunks.size) {
                delay(50)
                sendChunk(gatt, char, chunks[i])
            }
            delay(50)
            sendChunk(gatt, char, "END")
        }
    }

    private fun sendChunk(gatt: BluetoothGatt, char: BluetoothGattCharacteristic, data: String) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(char, data.toByteArray(Charsets.UTF_8), BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
            } else {
                @Suppress("DEPRECATION")
                char.value = data.toByteArray(Charsets.UTF_8)
                @Suppress("DEPRECATION")
                char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(char)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "writeCharacteristic failed", e)
        }
    }

    fun getConnectedAddresses(): List<String> = connections.keys.toList()

    fun disconnectAll() {
        connections.values.forEach { gatt ->
            try { gatt.disconnect(); gatt.close() } catch (e: SecurityException) {}
        }
        connections.clear()
        scope.cancel()
    }
}
