# MeshChat — Setup Guide

## ✅ Features in This Build

| Feature | Details |
|---------|---------|
| Google Sign-In | Firebase Auth with Google provider |
| Display Names | Set on first launch, visible to all mesh peers |
| E2E Encryption | ECDH + AES-256-GCM — relay nodes cannot read DMs |
| BLE Mesh | Multi-hop relay with TTL and dedup |
| Broadcast | Send to everyone (plaintext) |
| Private DM | Send encrypted to a specific peer only |
| Hop badge | Shows how many hops a message travelled |

---

## 🚀 Step-by-Step Setup

### Step 1 — Create a Firebase Project

1. Go to https://console.firebase.google.com
2. Click **"Add project"** → name it `MeshChat` → Continue
3. Disable Google Analytics (optional) → **Create project**

---

### Step 2 — Register Your Android App

1. In Firebase Console → click the **Android icon** (Add app)
2. Enter package name: `com.meshchat`
3. Enter app nickname: `MeshChat`
4. **SHA-1 fingerprint** — run this in terminal:
   ```
   ./gradlew signingReport
   ```
   Copy the `SHA1` value from the `debug` variant and paste it in Firebase.
5. Click **Register app**
6. Download **`google-services.json`**
7. **Replace** `app/google-services.json` with the downloaded file

---

### Step 3 — Enable Google Sign-In

1. Firebase Console → **Authentication** → **Sign-in method**
2. Click **Google** → Toggle **Enable** → Save
3. Note the **Web client ID** (looks like `123456789-abc.apps.googleusercontent.com`)

---

### Step 4 — Update Web Client ID

Open `app/src/main/res/values/strings.xml` and replace:

```xml
<string name="default_web_client_id">YOUR_WEB_CLIENT_ID_HERE</string>
```

with:

```xml
<string name="default_web_client_id">123456789-abc.apps.googleusercontent.com</string>
```

> **Tip:** The `google-services.json` you downloaded already contains this. The Gradle plugin
> auto-generates `R.string.default_web_client_id` — so if you placed the file correctly,
> you may not need to edit strings.xml manually.

---

### Step 5 — Open in Android Studio

1. `File → Open` → select the `MeshChat/` folder
2. Wait for Gradle sync to complete
3. If prompted, accept SDK/NDK installations

---

### Step 6 — Build & Run

1. Connect **2+ Android phones** via USB (API 26+, Bluetooth enabled)
2. Enable **Developer Options → USB Debugging** on each phone
3. Select a device in the toolbar → click ▶ **Run**
4. Grant Bluetooth permissions when prompted on each phone
5. Sign in with Google on each phone → set display names

---

## 🔒 How E2E Encryption Works

```
Phone A (Alice)                Phone B (Bob relay)          Phone C (Carlos)
──────────────                 ──────────────────           ──────────────
Alice wants to DM Carlos.

1. Alice fetches Carlos's EC public key (shared via GATT Identity characteristic)
2. Alice generates an ephemeral EC key pair
3. ECDH(Alice_ephemeral_private, Carlos_public) → shared secret
4. AES-256-GCM encrypt(message, derived_key) → ciphertext + IV
5. Send: { encryptedBody, senderPublicKey=ephemeral_pub, iv, recipientId=Carlos }

                              Bob receives the packet.
                              Bob sees: encrypted blob.
                              Bob CANNOT decrypt — he has neither
                              Carlos's private key nor the ephemeral private.
                              Bob just relays it forward (TTL-1).

                                                            Carlos receives it.
                                                            ECDH(Carlos_private, ephemeral_pub) → same shared secret
                                                            AES-256-GCM decrypt → plaintext ✓
```

**Relay nodes are mathematically excluded from reading DMs.**
Broadcast messages are unencrypted (tap the peer bar → select a recipient for DMs).

---

## 🧪 Testing the Mesh

### Two phones
- Both show "1 connected" within ~15 sec
- Type a message on A → appears on B instantly

### Three phones (relay)
- Place Phone C out of range of Phone A
- Phone B is in range of both
- Message from A → B relays → C receives with `↻1` hop badge

### Logcat
Filter tag `RelayEngine` to watch routing:
```
D/RelayEngine: Message FOR ME from Alice: Hello!
D/RelayEngine: RELAY a7f3bc91 TTL=6 → DE:AD:BE:EF:12:34
D/RelayEngine: DROP duplicate a7f3bc91
```

---

## 📁 Project Structure

```
MeshChat/
├── app/
│   ├── google-services.json          ← Replace with your real file
│   ├── src/main/
│   │   ├── AndroidManifest.xml
│   │   └── java/com/meshchat/
│   │       ├── MainActivity.kt       ← Nav host, DataStore, auth flow
│   │       ├── crypto/
│   │       │   └── E2EEncryption.kt  ← ECDH + AES-GCM hybrid encryption
│   │       ├── model/
│   │       │   └── MeshMessage.kt    ← Data models
│   │       ├── bluetooth/
│   │       │   ├── BleConstants.kt
│   │       │   ├── BleAdvertiser.kt
│   │       │   ├── BleScanner.kt
│   │       │   ├── GattServer.kt
│   │       │   └── GattClientManager.kt
│   │       ├── mesh/
│   │       │   ├── RelayEngine.kt    ← Core routing + decrypt-on-receive
│   │       │   └── MeshViewModel.kt  ← Ties everything together
│   │       └── ui/
│   │           ├── LoginScreen.kt
│   │           ├── ProfileSetupScreen.kt
│   │           ├── PermissionScreen.kt
│   │           ├── ChatScreen.kt
│   │           └── theme/Theme.kt
│   └── res/values/strings.xml        ← Put your web client ID here
└── SETUP.md                          ← You are here
```

---

## ⚠️ Common Issues

| Problem | Fix |
|---------|-----|
| `SIGN_IN_FAILED` | Check SHA-1 in Firebase matches your debug keystore |
| `default_web_client_id not found` | Confirm `google-services.json` is in `app/` folder |
| No peers found | Ensure BT is on, permissions granted, both phones have app open |
| `BLUETOOTH_ADVERTISE` denied | Go to Settings → Apps → MeshChat → Permissions → grant Nearby Devices |
| Build fails on `accompanist` | Sync Gradle — it auto-downloads the dependency |
