package com.example.sveglia

import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.sveglia.ui.main.AlarmRoute
import com.example.sveglia.ui.main.AlarmViewModel
import com.example.sveglia.ui.permissions.rememberAppPermissionsState
import com.example.sveglia.ui.theme.SvegliaTheme

class MainActivity : ComponentActivity() {

    private val repository by lazy {
        (application as SvegliaApplication).appContainer.alarmRepository
    }

    private val alarmViewModel: AlarmViewModel by viewModels {
        AlarmViewModel.factory(repository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setUpSplashScreen()

        setContent {
            SvegliaTheme {
                AlarmRoute(
                    viewModel = alarmViewModel,
                    permissions = rememberAppPermissionsState(
                        canScheduleExactAlarms = repository::canScheduleExactAlarms
                    )
                )
            }
        }
    }

    /**
     * The system splash screen (themed in Theme.Sveglia) is kept on screen until the saved
     * alarms are read from storage, or at most [MAX_SPLASH_DURATION_MS], then fades out.
     */
    private fun setUpSplashScreen() {
        val splashStart = SystemClock.uptimeMillis()
        val content: View = findViewById(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val timedOut = SystemClock.uptimeMillis() - splashStart >= MAX_SPLASH_DURATION_MS
                    return if (!alarmViewModel.uiState.value.isLoading || timedOut) {
                        content.viewTreeObserver.removeOnPreDrawListener(this)
                        true
                    } else {
                        false
                    }
                }
            }
        )

        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_ANIMATION_MS)
                .withEndAction { splashView.remove() }
                .start()
        }
    }

    private companion object {
        const val MAX_SPLASH_DURATION_MS = 1_500L
        const val SPLASH_EXIT_ANIMATION_MS = 300L
    }
}
