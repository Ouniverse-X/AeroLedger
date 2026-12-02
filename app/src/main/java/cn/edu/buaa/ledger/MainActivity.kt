package cn.edu.buaa.ledger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.edu.buaa.ledger.ui.*
import cn.edu.buaa.ledger.ui.theme.LedgerTheme

class MainActivity : ComponentActivity() {
    private val model: LedgerViewModel by viewModels()
    private var openedPlan by mutableStateOf<Long?>(null)
    override fun attachBaseContext(base:android.content.Context) {
        val config=android.content.res.Configuration(base.resources.configuration)
        config.setLocale(java.util.Locale.SIMPLIFIED_CHINESE)
        super.attachBaseContext(base.createConfigurationContext(config))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState);enableEdgeToEdge()
        if(savedInstanceState==null && intent.hasExtra("open_plan")) openedPlan=intent.getLongExtra("open_plan",-1)
        val playStartup = firstActivity && savedInstanceState == null &&
            intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            !intent.hasExtra("open_plan")
        firstActivity = false

        setContent {
            val appearance by model.appearanceSettings.collectAsStateWithLifecycle()
            var showingStartup by remember { mutableStateOf(playStartup) }
            LaunchedEffect(openedPlan) {
                if (openedPlan != null) showingStartup = false
            }
            BackHandler(showingStartup) { showingStartup = false }
            Box {
                LedgerRoot(model, openedPlan, { openedPlan = null },
                    replayStartup = { showingStartup = true }) { dark ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                if (showingStartup) {
                    val settings = appearance
                    LedgerTheme(settings?.mode ?: "system", settings?.color ?: "blue") {
                        StartupAnimation(ready = settings != null) { showingStartup = false }
                    }
                }
            }
        }
    }

    private companion object {
        var firstActivity = true
    }

    override fun onNewIntent(intent:Intent) {super.onNewIntent(intent);setIntent(intent);if(intent.hasExtra("open_plan")) openedPlan=intent.getLongExtra("open_plan",-1)}
    override fun onResume() {super.onResume();if(model.data.value.ready) model.restoreReminders()}
}
