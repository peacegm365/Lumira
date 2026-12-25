package io.github.qingying

import android.os.Bundle
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.qingying.data.AppLogger
import io.github.qingying.data.AndroidMediaRepository
import io.github.qingying.data.DouyinRepository
import io.github.qingying.data.FileAuthorPageRepository
import io.github.qingying.presentation.QingyingViewModel
import io.github.qingying.presentation.QingyingViewModelFactory
import io.github.qingying.ui.QingyingApp
import io.github.qingying.ui.applyPredictiveBackPreference
import io.github.qingying.ui.oobe.OobeScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        applyPredictiveBackPreference(this, getSharedPreferences("appearance", 0).getBoolean("predictive_back", true))
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        SingletonImageLoader.setSafe { context -> ImageLoader.Builder(context).components { add(AnimatedImageDecoder.Factory()) }.build() }
        val onboarding = getSharedPreferences("onboarding", 0)
        setContent {
            var completed by rememberSaveable { mutableStateOf(onboarding.getBoolean("completed", false)) }
            if (!completed) {
                OobeScreen {
                    onboarding.edit().putBoolean("completed", true).apply()
                    completed = true
                }
            } else {
                val factory = remember {
                    QingyingViewModelFactory(application, DouyinRepository(application), AndroidMediaRepository(application),
                        FileAuthorPageRepository(application), AppLogger)
                }
                val model: QingyingViewModel = viewModel(factory = factory)
                QingyingApp(model)
            }
        }
    }
}
