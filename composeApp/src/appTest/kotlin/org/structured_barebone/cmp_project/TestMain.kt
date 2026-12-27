package org.structured_barebone.cmp_project

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.core.context.stopKoin
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext

/**
 * The main dispatcher of a test that shows the app: everything runs at once on the thread that asks, as with
 * [Dispatchers.Unconfined], because lifecycle code insists on the main thread and the test thread has to qualify.
 *
 * It also remembers what ran on it. A coroutine that waits for another thread is cancelled with the app but returns to
 * the main dispatcher only later. If the test has removed the dispatcher by then, the coroutine fails, and the failure
 * is reported in whatever test runs next. [uninstall] waits for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TestMain : CoroutineDispatcher() {
    private val jobs = ConcurrentHashMap.newKeySet<Job>()

    override fun isDispatchNeeded(context: CoroutineContext): Boolean {
        context[Job]?.takeIf { it != NonCancellable }?.let(jobs::add)
        return false
    }

    /** Only `yield` gets here; [Dispatchers.Unconfined] knows how to treat it. */
    override fun dispatch(context: CoroutineContext, block: Runnable) = Dispatchers.Unconfined.dispatch(context, block)

    fun install() = Dispatchers.setMain(this)

    /** Ends the app with the view models of its hosts, then takes the dispatcher away. */
    fun uninstall(viewModels: List<ViewModelStore>) {
        viewModels.forEach { it.clear() }
        stopKoin()
        try {
            runBlocking { withTimeout(WAIT_MS) { jobs.joinAll() } }
        } catch (e: TimeoutCancellationException) {
            throw AssertionError("Still running after the end of the app: ${jobs.filterNot { it.isCompleted }}", e)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
