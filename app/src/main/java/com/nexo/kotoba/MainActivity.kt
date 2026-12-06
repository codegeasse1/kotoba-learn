package com.nexo.kotoba

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Screen { HOME, LEARN, REVIEW, GRAMMAR, DICTIONARY }

private data class Tab(val screen: Screen, val label: String, val filled: ImageVector, val outlined: ImageVector)

private val tabs = listOf(
    Tab(Screen.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab(Screen.LEARN, "Learn", Icons.Filled.MenuBook, Icons.Outlined.MenuBook),
    Tab(Screen.REVIEW, "Review", Icons.Filled.Quiz, Icons.Outlined.Quiz),
    Tab(Screen.GRAMMAR, "Grammar", Icons.Filled.Translate, Icons.Outlined.Translate),
    Tab(Screen.DICTIONARY, "Words", Icons.Filled.Search, Icons.Outlined.Search)
)

class MainActivity : ComponentActivity() {

    private lateinit var speaker: Speaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(applicationContext)
        enableEdgeToEdge()
        val store = Store(applicationContext)
        store.load()
        KanjiData.init(applicationContext)
        Gloss.attach(applicationContext)
        Gloss.ensure(store.nativeLang)
        Gloss.ensureTarget(store.target)
        AiEngine.init(applicationContext)
        Thread { DictionaryData.init(applicationContext) }.start()
        Thread { Verbs.init(applicationContext) }.start()
        Thread { LinguisticEngine.warmUp() }.start()
        speaker = Speaker(applicationContext)

        setContent {
            KotobaTheme {
                Gloss.ensure(store.nativeLang)
                Gloss.ensureTarget(store.target)
                var screen by remember { mutableStateOf(Screen.HOME) }
                var showProfile by remember { mutableStateOf(false) }
                var showAiTutor by remember { mutableStateOf(false) }
                var showModelManager by remember { mutableStateOf(false) }
                var quickQuizWords by remember { mutableStateOf<List<Word>?>(null) }

                val ctx = LocalContext.current
                val clipboard = LocalClipboardManager.current
                var crashLog by remember { mutableStateOf(CrashReporter.consumeLastCrash(ctx)) }
                var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
                LaunchedEffect(store.onboarded) {
                    if (!store.onboarded) return@LaunchedEffect
                    val info = Updater.check(ctx)
                    if (info != null && info.version != store.dismissedUpdate) updateInfo = info
                }

                BackHandler(enabled = showProfile || showAiTutor || quickQuizWords != null || screen != Screen.HOME) {
                    when {
                        quickQuizWords != null -> quickQuizWords = null
                        showAiTutor -> showAiTutor = false
                        showProfile -> showProfile = false
                        else -> screen = Screen.HOME
                    }
                }

                if (!store.onboarded) {
                    OnboardingDialog(store, onDone = { screen = Screen.HOME })
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        if (!showProfile && !showAiTutor && quickQuizWords == null) {
                            NavigationBar(tonalElevation = 2.dp) {
                                tabs.forEach { tab ->
                                    NavigationBarItem(
                                        selected = screen == tab.screen,
                                        onClick = { screen = tab.screen },
                                        icon = {
                                            Icon(
                                                imageVector = if (screen == tab.screen) tab.filled else tab.outlined,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = {
                                            Text(
                                                tab.label,
                                                fontSize = 11.sp,
                                                fontWeight = if (screen == tab.screen) FontWeight.Bold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) { pad ->
                    val contentMod = Modifier.padding(pad)
                    key(store.nativeLang, store.target) {
                        when {
                            quickQuizWords != null -> SmartQuizSession(
                                title = "AI Quick Arena",
                                words = quickQuizWords!!,
                                targetLang = store.target,
                                store = store,
                                speaker = speaker,
                                modifier = contentMod,
                                onClose = { quickQuizWords = null }
                            )
                            showAiTutor -> AiTutorScreen(
                                store = store,
                                speaker = speaker,
                                onOpenModelManager = { showModelManager = true },
                                modifier = contentMod,
                                onClose = { showAiTutor = false }
                            )
                            showProfile -> ProfileScreen(
                                store = store,
                                speaker = speaker,
                                onOpenModelManager = { showModelManager = true },
                                modifier = contentMod,
                                onClose = { showProfile = false }
                            )
                            else -> when (screen) {
                                Screen.HOME -> HomeScreen(
                                    store = store,
                                    speaker = speaker,
                                    modifier = contentMod,
                                    onNav = { screen = it },
                                    onOpenAiTutor = { showAiTutor = true },
                                    onOpenModelManager = { showModelManager = true },
                                    onOpenProfile = { showProfile = true },
                                    onStartQuickQuiz = { pool -> quickQuizWords = pool }
                                )
                                Screen.LEARN -> LearnScreen(
                                    store = store,
                                    speaker = speaker,
                                    modifier = contentMod,
                                    onOpenAiTutor = { showAiTutor = true }
                                )
                                Screen.REVIEW -> ReviewScreen(
                                    store = store,
                                    speaker = speaker,
                                    modifier = contentMod
                                )
                                Screen.GRAMMAR -> GrammarScreen(
                                    store = store,
                                    speaker = speaker,
                                    modifier = contentMod,
                                    onOpenAiTutor = { showAiTutor = true }
                                )
                                Screen.DICTIONARY -> WordsScreen(
                                    store = store,
                                    speaker = speaker,
                                    modifier = contentMod
                                )
                            }
                        }
                    }
                }

                if (showModelManager) {
                    ModelManagerSheet(
                        store = store,
                        onDismiss = { showModelManager = false }
                    )
                }

                crashLog?.let { log ->
                    AlertDialog(
                        onDismissRequest = { crashLog = null },
                        title = { Text("Diagnostic Log (Previous Error)") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text(log, fontSize = 11.sp)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(log))
                                crashLog = null
                            }) { Text("Copy & Close") }
                        },
                        dismissButton = {
                            TextButton(onClick = { crashLog = null }) { Text("Dismiss") }
                        }
                    )
                }

                updateInfo?.let { info ->
                    UpdateAvailableDialog(
                        info = info,
                        currentVersion = Updater.currentVersion(ctx),
                        onDismiss = {
                            store.dismissUpdate(info.version)
                            updateInfo = null
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speaker.isInitialized) speaker.shutdown()
    }
}
