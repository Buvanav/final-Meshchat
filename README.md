# MeshChat 🌐

**Offline Bluetooth Mesh Chat for Android**
No internet. No server. Messages hop phone-to-phone.

---

## How It Works

```
Phone A ──BLE──► Phone B ──BLE──► Phone C
  sends            relays           receives
```

Every phone is simultaneously:
- A **GATT Server** (accepts incoming connections)
- A **GATT Client** (connects outward to peers)
- A **Relay Node** (forwards messages it didn't originate)

Messages carry a **TTL (Time-To-Live)** counter. Each hop decrements it by 1.
When TTL reaches 0, the message is dropped — this prevents infinite loops.

A **seen-message cache** stores recent message IDs. If a message arrives that
was already processed, it's silently dropped — the second loop-prevention layer.

---

## Project Structure

```
app/src/main/java/com/meshchat/
│
├── MainActivity.kt              # Entry point, permission handling
│
├── model/
│   └── MeshMessage.kt          # Data classes: MeshMessage, MeshPeer, ChatMessage
│
├── bluetooth/
│   ├── BleConstants.kt         # Shared UUIDs, config values
│   ├── BleAdvertiser.kt        # Makes this phone visible to peers (BLE advertising)
│   ├── BleScanner.kt           # Discovers nearby MeshChat phones
│   ├── GattServer.kt           # Receives incoming BLE connections & messages
│   └── GattClientManager.kt   # Connects outward to peers, sends messages
│
├── mesh/
│   ├── RelayEngine.kt          # Core mesh logic: routing, forwarding, TTL, dedup
│   └── MeshViewModel.kt        # Ties all components together, exposes state to UI
│
└── ui/
    ├── ChatScreen.kt           # Jetpack Compose chat UI
    ├── PermissionScreen.kt     # Bluetooth permission request screen
    └── theme/
        └── Theme.kt            # Material 3 colour scheme (light + dark)
```

---

## Setup & Build

### Requirements
- Android Studio Hedgehog (2023.1.1) or newer
- Android SDK 34
- Two or more Android phones (API 26+, Android 8.0+)
- Bluetooth enabled on all devices

### Steps

1. **Open in Android Studio**
   ```
   File → Open → select the MeshChat/ folder
   ```

2. **Sync Gradle**
   Android Studio will prompt automatically. Click "Sync Now".

3. **Build & Run**
   - Connect your phone via USB (enable Developer Options + USB Debugging)
   - Click ▶ Run, or use `Shift+F10`
   - Install on **2 or more phones** for the mesh to work

4. **Grant permissions** when prompted on each phone

---

## Testing the Mesh

### Step 1 — Two phones
- Install on Phone A and Phone B
- Both should show "1 peer connected" within ~15 seconds
- Type a message on A → it appears on B instantly

### Step 2 — Three phones (relay)
- Install on Phone C, place it **out of Bluetooth range of Phone A**
  (other room, or disable BT on A briefly after connecting B–C)
- Phone B is in range of both A and C
- Message from A → B relays it → C receives it
- The `↻1` badge on the message shows it was relayed 1 hop

### Watching the relay in Logcat
Filter by tag `RelayEngine` to see:
```
D/RelayEngine: Message FOR ME from abc123: Hello!
D/RelayEngine: RELAYING a7f3bc91 TTL=6 to=*
D/RelayEngine: Routing: abc123 reachable via DE:AD:BE:EF:12:34
```

---

## Key Concepts

| Concept | Implementation |
|---------|----------------|
| Loop prevention | `seenIds` LinkedList cache (500 entries) |
| Hop limit | `ttl` field, decremented per relay, dropped at 0 |
| Peer discovery | BLE scan filter on `SERVICE_UUID` |
| Message transport | BLE GATT write + notify characteristic |
| Routing | Flood-first; routing table built from seen traffic |
| Identity | Random UUID + fun animal name, persisted in SharedPrefs |

---

## Customisation Ideas

- **Private rooms**: add a `roomId` field to `MeshMessage`, filter in `RelayEngine`
- **Encryption**: encrypt `body` with a shared passphrase before sending
- **Images**: chunk large payloads into multiple messages with a sequence header
- **Wi-Fi Direct fallback**: swap `GattClientManager` for a Wi-Fi Direct socket when BLE is unavailable
- **Persistent history**: pipe `chatMessages` into a Room database

---

## Permissions Used

| Permission | Why |
|-----------|-----|
| `BLUETOOTH_SCAN` | Discover nearby peers |
| `BLUETOOTH_CONNECT` | Connect to and communicate with peers |
| `BLUETOOTH_ADVERTISE` | Make this device visible to others |
| `ACCESS_FINE_LOCATION` | Required by Android <12 for BLE scanning |

---

## Architecture Diagram

```
┌─────────────────────────────────────────────┐
│                  UI Layer                   │
│   ChatScreen ◄──── MeshViewModel ────────►  │
│   PermissionScreen      │                   │
└─────────────────────────┼───────────────────┘
                          │ StateFlow
┌─────────────────────────▼───────────────────┐
│               Mesh Layer                    │
│              RelayEngine                    │
│   seenIds │ routingTable │ chatMessages      │
└──────┬────────────────────────┬─────────────┘
       │                        │
┌──────▼──────┐          ┌──────▼──────────────┐
│  GattServer │          │  GattClientManager   │
│  (listens)  │          │  (connects out)      │
└──────┬──────┘          └──────┬───────────────┘
       │                        │
┌──────▼────────────────────────▼───────────────┐
│              Bluetooth Layer                   │
│   BleAdvertiser          BleScanner            │
│   (be visible)           (find peers)          │
└────────────────────────────────────────────────┘
```

---

Built with ❤️ using Kotlin + Jetpack Compose + BLE GATT
