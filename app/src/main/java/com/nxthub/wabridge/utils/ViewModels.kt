package com.nxthub.wabridge.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nxthub.wabridge.WABridgeApp
import com.nxthub.wabridge.data.repository.Repository

/** Creates a ViewModel that receives the shared [Repository]. */
@Composable
inline fun <reified VM : ViewModel> repoViewModel(
    key: String? = null,
    crossinline factory: (Repository) -> VM
): VM {
    val app = LocalContext.current.applicationContext as WABridgeApp
    return viewModel(
        key = key,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = factory(app.repository) as T
        }
    )
}
