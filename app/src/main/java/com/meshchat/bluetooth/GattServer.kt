package com.meshchat.bluetooth

import android.bluetooth.*
import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.meshchat.model.MeshMessage

class GattServer(
    private val context: Context,
    private val getIdentityJson: () -> String,
    private val onMessageReceived: (MeshMessage) -> Unit,
    private val onClientConnected: (String) -> Unit = {}
) {
    private val TAG = "GattServer"
    private val gson = Gson()
    private var gattServer: BluetoothGattServer? = null
    private val writeBuffer = mutableMapOf<String, StringBuilder>()

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager

    private val serverCallback = object : BluetoothGattServerCallback() {

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Log.d(TAG, "Client connected: ${device.address}")
                    onClientConnected(device.address)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Log.d(TAG, "Client disconnected: ${device.address}")
                    writeBuffer.remove(device.address)
                }
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice, requestId: Int, offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == BleConstants.IDENTITY_CHAR_UUID) {
                val identity = getIdentityJson().toByteArray(Charsets.UTF_8)
                val chunk = if (offset < identity.size) identity.copyOfRange(offset, minOf(offset + 512, identity.size)) else ByteArray(0)
                try {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, chunk)
                } catch (e: SecurityException) { Log.e(TAG, "sendResponse failed", e) }
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean,
            offset: Int, value: ByteArray
        ) {
            if (characteristic.uuid == BleConstants.MESSAGE_CHAR_UUID) {
                val chunk = String(value, Charsets.UTF_8)
                val addr = device.address

                if (chunk.startsWith("BEGIN:")) {
                    writeBuffer[addr] = StringBuilder(chunk.removePrefix("BEGIN:"))
                } else if (chunk == "END") {
                    val full = writeBuffer.remove(addr)?.toString() ?: ""
                    try {
                        val msg = gson.fromJson(full, MeshMessage::class.java)
                        onMessageReceived(msg)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to parse message: $full", e)
                    }
                } else {
                    writeBuffer.getOrPut(addr) { StringBuilder() }.append(chunk)
                }

                if (responseNeeded) {
                    try {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                    } catch (e: SecurityException) { Log.e(TAG, "sendResponse failed", e) }
                }
            }
        }
    }

    fun start() {
        try {
            gattServer = bluetoothManager.openGattServer(context, serverCallback)

            val service = BluetoothGattService(BleConstants.SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)

            val msgChar = BluetoothGattCharacteristic(
                BleConstants.MESSAGE_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )

            val identityChar = BluetoothGattCharacteristic(
                BleConstants.IDENTITY_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )

            service.addCharacteristic(msgChar)
            service.addCharacteristic(identityChar)
            gattServer?.addService(service)
            Log.d(TAG, "GATT server started")
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to start GATT server", e)
        }
    }

    fun stop() {
        try {
            gattServer?.close()
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to close GATT server", e)
        }
    }
}
