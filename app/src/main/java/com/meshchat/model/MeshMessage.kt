package com.meshchat.model

import java.util.UUID

/**
 * A message travelling through the BLE mesh.
 *
 * E2E encryption model:
 *  - Every user generates an EC key-pair on first launch (stored in Android Keystore).
 *  - When A wants to send to C, A looks up C's public key from the peer directory.
 *  - A encrypts the body with C's public key (ECIES / AES-GCM hybrid).
 *  - Relay nodes (B) see the encrypted blob but cannot decrypt it.
 *  - Only C's private key can decrypt.
 *
 *  For broadcast messages (recipientId == null) the body is sent plaintext
 *  so every peer can read it (legacy behaviour, shown as "To: Everyone").
 */
data class MeshMessage(
    val id: String = UUID.randomUUID().toString(),
    val senderId: String,           // sender's userId (Firebase UID)
    val senderName: String,         // display name at send time
    val senderPublicKey: String,    // Base64 encoded EC public key of sender
    val recipientId: String?,       // null = broadcast; else target userId
    val encryptedBody: String,      // Base64(AES-GCM ciphertext) for DM; plaintext for broadcast
    val encryptedAesKey: String?,   // Base64(EC-encrypted AES key) – only for DMs
    val iv: String?,                // Base64 IV for AES-GCM decryption
    val timestamp: Long = System.currentTimeMillis(),
    val ttl: Int = 7,               // hops remaining
    val hopCount: Int = 0           // hops taken so far
)

/** A peer discovered nearby via BLE. */
data class MeshPeer(
    val deviceAddress: String,
    val userId: String,
    val displayName: String,
    val publicKey: String,          // Base64 EC public key — used to encrypt DMs to this peer
    var rssi: Int = 0,
    var lastSeen: Long = System.currentTimeMillis(),
    var isConnected: Boolean = false
)

/** A message entry rendered in the chat UI. */
data class ChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val body: String,               // already decrypted or broadcast text
    val timestamp: Long,
    val hopCount: Int,
    val isOwn: Boolean,
    val isDirect: Boolean,          // true = DM (encrypted); false = broadcast
    val recipientId: String?,
    val recipientName: String?
)
