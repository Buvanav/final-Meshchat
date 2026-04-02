package com.meshchat.bluetooth

import java.util.UUID

object BleConstants {
    /** Service UUID that all MeshChat devices advertise */
    val SERVICE_UUID: UUID = UUID.fromString("12345678-1234-5678-1234-56789abcdef0")

    /** Characteristic: peer writes a MeshMessage JSON blob here */
    val MESSAGE_CHAR_UUID: UUID = UUID.fromString("12345678-1234-5678-1234-56789abcdef1")

    /** Characteristic: peer reads our userId + displayName + publicKey JSON */
    val IDENTITY_CHAR_UUID: UUID = UUID.fromString("12345678-1234-5678-1234-56789abcdef2")

    /** Max BLE payload per write (ATT MTU - 3 bytes) */
    const val MAX_PAYLOAD_BYTES = 512

    /** How long to keep a seen-message ID in the cache */
    const val SEEN_CACHE_SIZE = 500

    /** Default TTL for new messages */
    const val DEFAULT_TTL = 7

    /** BLE scan window duration ms */
    const val SCAN_DURATION_MS = 10_000L

    /** Pause between scan windows ms */
    const val SCAN_PAUSE_MS = 2_000L

    /** Connection attempt timeout ms */
    const val CONNECT_TIMEOUT_MS = 8_000L

    /** SOS Message identification */
    const val SOS_PREFIX = "##SOS##"
}
