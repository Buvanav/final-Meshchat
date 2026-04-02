package com.meshchat

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.lifecycleScope
import com.google.firebase.auth.FirebaseAuth
import com.meshchat.mesh.MeshViewModel
import com.meshchat.ui.*
import com.meshchat.ui.theme.MeshChatTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val android.content.Context.dataStore by preferencesDataStore(name = "mesh_prefs")
private val KEY_DISPLAY_NAME = stringPreferencesKey("display_name")

class MainActivity : ComponentActivity() {

    private val viewModel: MeshViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Create notification channel for API 26+
        com.meshchat.util.NotificationHelper.createNotificationChannel(this)

        // Init E2E keys on startup
        viewModel.initKeys()

        setContent {
            MeshChatTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MeshChatApp(viewModel = viewModel)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.stopMesh()
    }
}

enum class AppScreen {
    PERMISSION, LOGIN, PROFILE_SETUP, CHAT
}

@Composable
fun MeshChatApp(viewModel: MeshViewModel) {
    val activity = androidx.compose.ui.platform.LocalContext.current as MainActivity

    var screen by remember { mutableStateOf(AppScreen.PERMISSION) }
    var pendingUid by remember { mutableStateOf("") }
    var pendingName by remember { mutableStateOf("") }
    var pendingPhoto by remember { mutableStateOf<String?>(null) }

    // Check saved display name in DataStore
    LaunchedEffect(Unit) {
        val prefs = activity.dataStore.data.first()
        val savedName = prefs[KEY_DISPLAY_NAME]
        val firebaseUser = FirebaseAuth.getInstance().currentUser
        if (firebaseUser != null && savedName != null) {
            viewModel.setUser(firebaseUser.uid, savedName, firebaseUser.photoUrl?.toString())
            screen = AppScreen.CHAT
            viewModel.startMesh(activity)
        }
    }

    when (screen) {
        AppScreen.PERMISSION -> {
            PermissionScreen(onGranted = { screen = AppScreen.LOGIN })
        }

        AppScreen.LOGIN -> {
            LoginScreen(onLoggedIn = { uid, name, photo ->
                pendingUid = uid
                pendingName = name
                pendingPhoto = photo
                // Check if we already have a saved display name
                activity.lifecycleScope.launch {
                    val prefs = activity.dataStore.data.first()
                    val savedName = prefs[KEY_DISPLAY_NAME]
                    if (savedName != null) {
                        viewModel.setUser(uid, savedName, photo)
                        screen = AppScreen.CHAT
                        viewModel.startMesh(activity)
                    } else {
                        screen = AppScreen.PROFILE_SETUP
                    }
                }
            })
        }

        AppScreen.PROFILE_SETUP -> {
            ProfileSetupScreen(
                suggestedName = pendingName,
                photoUrl = pendingPhoto,
                onConfirm = { displayName ->
                    activity.lifecycleScope.launch {
                        // Persist display name
                        activity.dataStore.edit { it[KEY_DISPLAY_NAME] = displayName }
                        viewModel.setUser(pendingUid, displayName, pendingPhoto)
                        screen = AppScreen.CHAT
                        viewModel.startMesh(activity)
                    }
                }
            )
        }

        AppScreen.CHAT -> {
            ChatScreen(
                viewModel = viewModel,
                onSignOut = {
                    FirebaseAuth.getInstance().signOut()
                    viewModel.stopMesh()
                    activity.lifecycleScope.launch {
                        activity.dataStore.edit { it.remove(KEY_DISPLAY_NAME) }
                    }
                    screen = AppScreen.LOGIN
                }
            )
        }
    }
}
