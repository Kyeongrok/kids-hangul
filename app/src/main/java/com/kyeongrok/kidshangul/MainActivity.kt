package com.kyeongrok.kidshangul

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 앱 안의 화면들이다. Home은 공부할 것을 고르는 첫 화면이다. */
private enum class Screen { Home, Hangul, Numbers, Alphabet, Lego }

private class StudyEntry(val label: String, val icon: ImageVector, val target: Screen)

private val STUDY_ENTRIES = listOf(
    StudyEntry("한글 배우기", AppIcons.Hangul, Screen.Hangul),
    StudyEntry("숫자 공부", AppIcons.Numbers, Screen.Numbers),
    StudyEntry("알파벳", AppIcons.Alphabet, Screen.Alphabet),
    StudyEntry("레고 찾기", AppIcons.Lego, Screen.Lego),
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 따라 쓰기 화면은 밝은 바다 그림이라 늘 밝은 테마로 둔다.
        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { MainScreen(viewModel) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    // 처음 켜면 마지막으로 하던 공부를, 기록이 없으면 고르는 화면을 연다.
    var screen by rememberSaveable {
        val last = AppSettings.loadLastScreen(context)
        mutableStateOf(Screen.entries.find { it.name == last } ?: Screen.Home)
    }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(screen) { AppSettings.saveLastScreen(context, screen.name) }
    BackHandler(screen != Screen.Home) { screen = Screen.Home }

    val update by viewModel.update.collectAsStateWithLifecycle()
    val updateProgress by viewModel.updateProgress.collectAsStateWithLifecycle()
    var updateAsked by rememberSaveable { mutableStateOf(false) }
    val checkUpdate = {
        viewModel.checkForUpdate { result ->
            when (result) {
                // 예전에 '나중에'를 눌렀어도 직접 확인했으면 설치 안내를 다시 띄운다.
                is UpdateCheck.Newer -> updateAsked = false
                is UpdateCheck.UpToDate ->
                    Toast.makeText(context, "최신 버전입니다 (v${BuildConfig.VERSION_NAME})", Toast.LENGTH_SHORT).show()
                is UpdateCheck.Failed -> Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    // 이 앱이 APK를 설치해도 되는지 먼저 확인한다. 설치 중에 허락을 받으러 설정에 가면 Android가 그 설치를 버리기 때문이다.
    var askInstallPermission by rememberSaveable { mutableStateOf(false) }
    var installAfterPermission by rememberSaveable { mutableStateOf(false) }
    val install = {
        if (context.packageManager.canRequestPackageInstalls()) viewModel.installUpdate() else askInstallPermission = true
    }
    // 설정에서 허락하고 돌아오면 바로 설치를 시작한다.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (installAfterPermission && context.packageManager.canRequestPackageInstalls()) {
            installAfterPermission = false
            viewModel.installUpdate()
        }
    }
    if (askInstallPermission) {
        AlertDialog(
            onDismissRequest = { askInstallPermission = false },
            title = { Text("설치 허락이 필요해요") },
            text = { Text("새 버전을 설치하려면 이 앱에 앱 설치를 허락해야 해요. 설정에서 「이 출처 허용」을 켜고 뒤로 돌아오면 바로 설치를 시작해요.") },
            confirmButton = {
                TextButton(onClick = {
                    askInstallPermission = false
                    installAfterPermission = true
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    )
                }) { Text("설정 열기") }
            },
            dismissButton = { TextButton(onClick = { askInstallPermission = false }) { Text("나중에") } },
        )
    }

    if (settingsOpen) SettingsDialog(viewModel, onCheckUpdate = checkUpdate, onDismiss = { settingsOpen = false })

    update?.takeIf { !updateAsked }?.let { release ->
        AlertDialog(
            onDismissRequest = { updateAsked = true },
            title = { Text("새 버전") },
            text = { Text("새 버전 ${release.version}이 나왔습니다. 받아서 설치할까요?\n설치가 끝나면 앱이 닫히니 다시 열어 주세요.") },
            confirmButton = {
                TextButton(onClick = {
                    updateAsked = true
                    install()
                }) { Text("설치") }
            },
            dismissButton = { TextButton(onClick = { updateAsked = true }) { Text("나중에") } },
        )
    }

    val home = { screen = Screen.Home }
    Scaffold(
        topBar = {
            // 따라 쓰기는 화면을 넓게 쓰도록 막대를 두지 않고 화면 안에 뒤로 버튼을 둔다.
            if (screen == Screen.Home) {
                TopAppBar(
                    title = { AppTitle() },
                    actions = {
                        IconButton(onClick = { settingsOpen = true }) {
                            Icon(Icons.Filled.Settings, contentDescription = "설정")
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // 받는 중이면 어느 화면에서든 진행 막대를, 홈에서는 '나중에'를 눌렀어도 설치 버튼을 보여 준다.
            updateProgress?.let { progress ->
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            } ?: update?.takeIf { screen == Screen.Home }?.let { release ->
                TextButton(onClick = { install() }, modifier = Modifier.fillMaxWidth()) {
                    Text("새 버전 ${release.version} 설치")
                }
            }
            when (screen) {
                Screen.Home -> HomeScreen(
                    onOpen = { screen = it },
                    onExit = { (context as? Activity)?.finishAndRemoveTask() },
                )
                Screen.Hangul -> HangulScreen(onBack = home)
                Screen.Numbers -> NumberScreen(onBack = home)
                Screen.Alphabet -> AlphabetScreen(onBack = home)
                Screen.Lego -> LegoScreen(onBack = home)
            }
        }
    }
}

@Composable
private fun AppTitle() {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("키즈 한글")
        Text(
            "v${BuildConfig.VERSION_NAME}",
            Modifier.padding(start = 8.dp, bottom = 2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** 공부할 것을 고르는 첫 화면. 아이가 누르기 쉽게 큰 칸으로 늘어놓고 맨 끝에 종료를 둔다. */
@Composable
private fun HomeScreen(onOpen: (Screen) -> Unit, onExit: () -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(STUDY_ENTRIES, key = { it.target.name }) { entry ->
            HomeTile(entry.label, entry.icon, MaterialTheme.colorScheme.primary) { onOpen(entry.target) }
        }
        item(key = "exit") {
            HomeTile("종료", Icons.AutoMirrored.Filled.ExitToApp, MaterialTheme.colorScheme.error, onExit)
        }
    }
}

@Composable
private fun HomeTile(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(icon, contentDescription = null, Modifier.size(56.dp), tint = tint)
            Text(label, style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun SettingsDialog(viewModel: MainViewModel, onCheckUpdate: () -> Unit, onDismiss: () -> Unit) {
    val checkingUpdate by viewModel.checkingUpdate.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("설정") },
        text = {
            Column {
                Text("앱 버전 v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onCheckUpdate, enabled = !checkingUpdate) {
                    Text(if (checkingUpdate) "확인 중…" else "업데이트 확인")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}
