package org.structured_barebone.navigation

import androidx.compose.runtime.Composable
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializerOrNull
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.structured_barebone.feature.FeatureAccess
import org.structured_barebone.feature.FeatureModule
import kotlin.reflect.KClass

/**
 * Everything a feature brings to the app in one value: its [module] (identity, Koin modules, hooks) and its user
 * interface. The host lists the value once, in `InstalledFeatures.kt`; [AppFeatures] checks that it is complete.
 *
 * @property startPage the route shown first, instead of the one of the base; at most one feature may name one.
 * @property signInLinks the paths of links to pages around the sign-in, such as `/reset-password`. The sign-in screen of the
 * feature shows them and gets the link from [AppLinks.signIn].
 * @property hiddenMenuEntries filled by [withoutMenuEntry]; sub pages may still name such an entry as their parent.
 */
data class AppFeature(
    val module: FeatureModule,
    val pages: List<FeaturePage<*>> = emptyList(),
    val menu: List<MenuEntry> = emptyList(),
    val startPage: Any? = null,
    val slots: List<SlotContent> = emptyList(),
    val signInLinks: List<String> = emptyList(),
    val hiddenMenuEntries: Set<KClass<*>> = emptySet(),
) {
    /** For a product that brings its own page for [route] or none; without one, take the menu entry away too. */
    fun withoutPage(route: KClass<*>): AppFeature = copy(pages = pages.filter { it.route != route })

    /** Hides the entry; the page and its sub pages can still be opened. */
    fun withoutMenuEntry(route: KClass<*>): AppFeature =
        copy(menu = menu.filter { it.route::class != route }, hiddenMenuEntries = hiddenMenuEntries + route)
}

/**
 * Something a feature shows. It is there only while the user may see [featureId] and holds all [permissions], or while
 * its [guestContent] is open to guests.
 */
sealed interface FeaturePart {
    /** One of the feature ids of the module; null when the part belongs to the module as a whole. */
    val featureId: String?
    val permissions: Set<String>

    /**
     * The key of the content the server can open to guests, or [FeatureAccess.OPEN_TO_GUESTS]. Null means that the part
     * needs an account.
     */
    val guestContent: String?
}

/** A page of the app, see [page]. It does not appear in the menu by itself; that takes a [MenuEntry]. */
class FeaturePage<T : Any>(
    val route: KClass<T>,
    /** The route of the menu entry that stays selected while this sub page is open. */
    val parent: KClass<*>?,
    override val featureId: String?,
    override val permissions: Set<String>,
    override val guestContent: String?,
    links: List<String>,
    val content: @Composable (route: T, navigator: AppNavigator) -> Unit,
) : FeaturePart {
    // The navigation looks the serializer up in the same way, but only when the pages are first drawn.
    @OptIn(InternalSerializationApi::class)
    private val serializer: KSerializer<T> =
        requireNotNull(route.serializerOrNull()) { "The route ${route.simpleName} must be @Serializable" }

    internal val links: List<LinkPath> = links.map(::LinkPath)

    internal fun linkProblems(): List<String> = links.flatMap { it.problems(serializer.descriptor) }

    /** The route with the [values] of a link; null when one has the wrong type or the route itself refuses it. */
    internal fun fromLink(values: Map<String, String>): T? {
        val type = serializer.descriptor
        val json = values.mapValues { (name, text) -> type.getElementDescriptor(type.getElementIndex(name)).linkValue(text) ?: return null }
        return runCatching { Json.decodeFromJsonElement(serializer, JsonObject(json)) }.getOrNull()
    }

    /** Names the page in saved state. */
    internal val name: String get() = serializer.descriptor.serialName

    @Suppress("UNCHECKED_CAST")
    internal fun encode(route: Any): String = Json.encodeToString(serializer, route as T)

    /** Null for text that an earlier version of the app wrote and this one cannot read. */
    internal fun decode(text: String): T? = runCatching { Json.decodeFromString(serializer, text) }.getOrNull()
}

/**
 * Declares the page of the route type [T], a `@Serializable` object or data class whose properties (text, numbers,
 * booleans, enums) are the parameters of the page. The type must not be private: its serializer would not be found.
 *
 * @param links the paths of links that open the page, for example `/notes/{id}` for a route with the property `id`; see
 * [AppLinks]. A page must not change anything only because it was opened.
 */
inline fun <reified T : Any> page(
    parent: KClass<*>? = null,
    featureId: String? = null,
    permissions: Set<String> = emptySet(),
    guestContent: String? = null,
    links: List<String> = emptyList(),
    noinline content: @Composable (route: T, navigator: AppNavigator) -> Unit,
): FeaturePage<T> = FeaturePage(T::class, parent, featureId, permissions, guestContent, links, content)

/**
 * An entry of the bottom bar (phones) or side rail (tablets and desktop).
 *
 * @property route the page it opens, for example a route object; the entry is hidden while the user may not see that page.
 * @property order smaller numbers come first. The base uses 100 (home) and 200 (profile).
 * @property guestContent null for that of the page.
 */
class MenuEntry(
    val route: Any,
    val label: StringResource,
    val icon: DrawableResource,
    val order: Int = 1_000,
    override val featureId: String? = null,
    override val permissions: Set<String> = emptySet(),
    override val guestContent: String? = null,
) : FeaturePart

/** The places of the base that a feature can fill. */
enum class AppSlot {
    /** Beside the actions of every `ScreenHeader`, for example an icon button. */
    TOP_BAR,

    /** Sections on the home page. */
    HOME,

    /** Sections on the profile page. */
    PROFILE,
}

/** Content for a [slot]; contributions with a smaller [order] come first. */
class SlotContent(
    val slot: AppSlot,
    val order: Int = 0,
    override val featureId: String? = null,
    override val permissions: Set<String> = emptySet(),
    override val guestContent: String? = null,
    val content: @Composable (navigator: AppNavigator) -> Unit,
) : FeaturePart
