package org.structured_barebone.cmp_project

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner

/**
 * Behaves like an Android activity: [recreate] destroys it and shows the same content in a new one, which gets the view
 * models and the saved state of the old one. [restartProcess] does the same after the system ended the process: the view
 * models are gone and only the saved state is left.
 */
class RecreatableHost : ViewModelStoreOwner {
    /** One for each process; for [TestMain.uninstall], because nothing ends the coroutines of a process the test has left. */
    val viewModelStores = mutableListOf(ViewModelStore())
    override val viewModelStore get() = viewModelStores.last()
    private var activity by mutableStateOf(Activity(emptyMap()))

    /** The same hash for every instance: the position in the composition does not change with a new activity either. */
    private class Activity(savedState: Map<String, List<Any?>>) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        val savedState = SaveableStateRegistry(savedState) { true }
        override fun hashCode() = 0
        override fun equals(other: Any?) = this === other
    }

    fun recreate() {
        val savedState = activity.savedState.performSave()
        activity.lifecycle.currentState = Lifecycle.State.DESTROYED
        activity = Activity(savedState)
    }

    fun restartProcess() {
        viewModelStores += ViewModelStore()
        recreate()
    }

    @Composable
    fun Content(content: @Composable () -> Unit) = key(activity) {
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides this,
            LocalLifecycleOwner provides activity,
            LocalSaveableStateRegistry provides activity.savedState,
            content = content,
        )
    }
}
