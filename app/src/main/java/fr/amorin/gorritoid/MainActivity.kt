package fr.amorin.gorritoid

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.amorin.gorritoid.ui.ChangeScreen
import fr.amorin.gorritoid.ui.ChangesScreen
import fr.amorin.gorritoid.ui.DiffScreen
import fr.amorin.gorritoid.ui.GorritoidTheme
import fr.amorin.gorritoid.ui.MainViewModel
import fr.amorin.gorritoid.ui.Screen
import fr.amorin.gorritoid.ui.SetupScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GorritoidTheme {
                Surface(Modifier.fillMaxSize()) {
                    BackHandler(enabled = vm.stack.size > 1) { vm.back() }
                    val selfId = vm.self?.accountId ?: 0
                    when (val screen = vm.stack.lastOrNull()) {
                        null, Screen.Setup -> SetupScreen(vm.settings, canGoBack = vm.stack.size > 1, onBack = { vm.back() }, onSave = vm::saveSettings)
                        is Screen.Changes -> ChangesScreen(screen.state, selfId, onOpen = { vm.openChange(it.project, it.number) }, onSettings = vm::openSetup)
                        is Screen.Change -> ChangeScreen(screen.state, selfId, onBack = { vm.back() }, onFile = { vm.openDiff(screen.state, it) }, onOpenChange = vm::openLinkedChange)
                        is Screen.Diff -> DiffScreen(screen.state, onBack = { vm.back() })
                    }
                    vm.message?.let { text ->
                        LaunchedEffect(text) {
                            delay(2500)
                            vm.message = null
                        }
                        Box(Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp).padding(bottom = 72.dp), contentAlignment = Alignment.BottomCenter) {
                            Snackbar { Text(text) }
                        }
                    }
                }
            }
        }
    }
}
