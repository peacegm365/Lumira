package io.github.qingying.presentation

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.github.qingying.domain.AuthorPageRepository
import io.github.qingying.domain.Diagnostics
import io.github.qingying.domain.MediaRepository
import io.github.qingying.domain.NativeCommandPort

class QingyingViewModelFactory(
    private val application: Application,
    private val commandPort: NativeCommandPort,
    private val mediaRepository: MediaRepository,
    private val authorPageRepository: AuthorPageRepository,
    private val diagnostics: Diagnostics,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(QingyingViewModel::class.java))
        return QingyingViewModel(application, commandPort, mediaRepository, authorPageRepository, diagnostics) as T
    }
}
