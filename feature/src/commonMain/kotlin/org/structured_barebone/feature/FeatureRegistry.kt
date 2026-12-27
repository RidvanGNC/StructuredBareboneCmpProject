package org.structured_barebone.feature

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.koin.core.module.Module
import org.structured_barebone.data.client.runIsolated

/**
 * A capability compiled into the app: its identity, the features it offers, the Koin modules it needs and
 * start-up hooks. Nothing here is downloaded or executed at run time; the server can only change which
 * compiled features are visible (see [FeatureVisibilityPolicy]).
 *
 * The hooks of all modules run one after the other, so a hook has to return; it must not collect a flow forever.
 *
 * @property featureIds the user-facing features of the module. A module without any is infrastructure and is
 * always active.
 * @property excludes the ids of modules that cannot be in the same app, because both replace the same part of it. An app
 * with both does not start. Write it as `excludes = setOf("...")`: the setup tool (`tools/setup`) reads it from the source.
 * @property onStartup runs once per process.
 * @property onSignedIn runs once per session, after every [onStartup]; cancelled when the session ends. Without a
 * backend there is no sign-in and it runs once per process.
 * @property onSessionEnded runs once per session, however it ended (sign-out, expiry, rejected refresh). It clears what
 * the feature keeps for the user on the device; server calls belong in a `SignOutStep`.
 */
data class FeatureModule(
    val id: String,
    val version: String,
    val featureIds: List<String> = emptyList(),
    val koinModules: List<Module> = emptyList(),
    val excludes: Set<String> = emptySet(),
    val onStartup: suspend () -> Unit = {},
    val onSignedIn: suspend () -> Unit = {},
    val onSessionEnded: suspend () -> Unit = {},
)

/**
 * Decides which compiled features the user may see. The base template shows everything ([AllFeaturesVisible]);
 * an entitlement-controlled product replaces it, for example with the one in the optional tenant package.
 * The decision is evaluated on every call, so a policy backed by changing state stays current; such a policy
 * also emits on [changes] so the UI can read it again.
 */
fun interface FeatureVisibilityPolicy {
    fun isVisible(moduleId: String, featureId: String): Boolean

    /** Emits whenever [isVisible] may have started to answer differently. Static policies never emit. */
    val changes: Flow<Unit> get() = emptyFlow()
}

object AllFeaturesVisible : FeatureVisibilityPolicy {
    override fun isVisible(moduleId: String, featureId: String): Boolean = true
}

/** The compiled-in feature modules and what the current policy lets the user see. */
class FeatureRegistry(
    val modules: List<FeatureModule>,
    private val policy: FeatureVisibilityPolicy = AllFeaturesVisible,
) {
    init {
        val duplicates = modules.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Feature module ids must be unique: $duplicates" }
    }

    /** See [FeatureVisibilityPolicy.changes]. */
    val changes: Flow<Unit> get() = policy.changes

    fun isVisible(moduleId: String, featureId: String): Boolean = policy.isVisible(moduleId, featureId)

    fun visibleFeatureIds(moduleId: String): List<String> =
        modules.firstOrNull { it.id == moduleId }?.featureIds.orEmpty().filter { policy.isVisible(moduleId, it) }

    /** Modules that are infrastructure or offer at least one visible feature. */
    fun activeModules(): List<FeatureModule> = modules.filter { isActive(it.id) }

    /** See [activeModules]; false for a module that is not installed. */
    fun isActive(moduleId: String): Boolean {
        val module = modules.firstOrNull { it.id == moduleId } ?: return false
        return module.featureIds.isEmpty() || visibleFeatureIds(moduleId).isNotEmpty()
    }

    suspend fun start() = runHooks("onStartup") { it.onStartup }

    suspend fun signedIn() = runHooks("onSignedIn") { it.onSignedIn }

    /** Time-limited per hook: the next user cannot get in before it returns. */
    suspend fun sessionEnded() = runHooks("onSessionEnded", SESSION_ENDED_TIMEOUT_MILLIS) { it.onSessionEnded }

    /** In registration order; a failing hook is logged and does not stop the others. */
    private suspend fun runHooks(name: String, timeoutMillis: Long? = null, hook: (FeatureModule) -> suspend () -> Unit) =
        modules.forEach { runIsolated("${it.id}.$name", timeoutMillis, hook(it)) }

    private companion object {
        const val SESSION_ENDED_TIMEOUT_MILLIS = 5_000L
    }
}
