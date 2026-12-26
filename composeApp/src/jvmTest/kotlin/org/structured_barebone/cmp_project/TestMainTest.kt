package org.structured_barebone.cmp_project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.koin.core.context.startKoin
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals

class TestMainTest {
    private class Page : ViewModel()

    @Test
    fun what_the_app_leaves_running_returns_before_the_main_dispatcher_is_gone() {
        val events = CopyOnWriteArrayList<String>()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> events += "uncaught: $error" }
        try {
            val waiting = CountDownLatch(2)
            suspend fun work(name: String) = try {
                yield()
                // Like a request or a file: it cannot be interrupted.
                withContext(Dispatchers.IO) {
                    waiting.countDown()
                    Thread.sleep(200)
                }
            } finally {
                events += "$name has returned"
            }
            val main = TestMain().apply { install() }
            val pages = ViewModelStore()
            pages.put("page", Page().apply { viewModelScope.launch { work("page") } })
            startKoin {
                modules(
                    module {
                        single(createdAtStart = true) {
                            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).apply { launch { work("app") } }
                        } onClose { it?.cancel() }
                    },
                )
            }
            waiting.await()

            main.uninstall(listOf(pages))
            events += "uninstalled"
            Thread.sleep(400)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
        assertEquals(listOf("app has returned", "page has returned", "uninstalled"), events.sorted())
        assertEquals("uninstalled", events.last())
    }
}
