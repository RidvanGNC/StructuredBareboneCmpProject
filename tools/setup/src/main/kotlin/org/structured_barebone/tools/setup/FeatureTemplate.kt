package org.structured_barebone.tools.setup

/** The files of a new feature module: one page with its view model, texts in English and Turkish, Koin module and tests. */
class FeatureTemplate(private val name: String, basePackage: String) {
    private val type = Modules.pascalCase(name)
    private val key = name.replace('-', '_')
    private val title = name.split('-').joinToString(" ").replaceFirstChar { it.uppercase() }
    private val base = basePackage
    private val pack = "$basePackage.packages.$key"

    fun write(files: ProjectFiles) {
        val folder = "packages/$name"
        if (files.existsIn(folder)) throw SetupError("$folder exists already")
        val code = "$folder/src/commonMain/kotlin/${pack.replace('.', '/')}"
        val test = "$folder/src/commonTest/kotlin/${pack.replace('.', '/')}"
        val resources = "$folder/src/commonMain/composeResources"
        mapOf(
            "$folder/README.md" to readme(),
            "$folder/build.gradle.kts" to build(),
            "$resources/drawable/ic_$key.xml" to icon(),
            "$resources/values/strings.xml" to strings("This page is part of packages/$name.", "What it does stands here.", "Show details", "Hide details"),
            "$resources/values-tr/strings.xml" to strings("Bu sayfa packages/$name modülünün parçasıdır.", "Ne yaptığı burada yazar.", "Ayrıntıları göster", "Ayrıntıları gizle"),
            "$code/${type}Feature.kt" to feature(),
            "$code/${type}Screen.kt" to screen(),
            "$code/${type}ViewModel.kt" to viewModel(),
            "$code/di/${type}Module.kt" to koinModule(),
            "$test/${type}Test.kt" to test(),
        ).forEach { (path, text) -> files.write(path, text.trimIndent() + "\n") }
    }

    private fun readme() = """
        # $title

        An optional feature module: one page, `${type}Page`, with an entry in the menu.

        - Installed in three places, which `scripts/setup.sh module add $name` and `module remove $name` edit: `settings.gradle.kts`,
          `composeApp/build.gradle.kts` and `InstalledFeatures.kt`.
        - Pages, menu entries, slots, permissions and guests: `navigation/README.md`.
        - Texts are in `src/commonMain/composeResources`, in every language of the app.
    """

    private fun build() = """
        plugins {
            id("kmp-library")
            alias(libs.plugins.composeMultiplatform)
            alias(libs.plugins.composeCompiler)
            alias(libs.plugins.kotlinx.serialization)
        }

        kotlin {
            android {
                namespace = "$pack"
                androidResources { enable = true }
            }

            sourceSets {
                commonMain.dependencies {
                    implementation(libs.compose.runtime)
                    implementation(libs.compose.foundation)
                    implementation(libs.compose.material3)
                    implementation(libs.compose.ui)
                    implementation(libs.compose.components.resources)
                    implementation(libs.androidx.lifecycle.runtimeCompose)
                    implementation(libs.androidx.lifecycle.viewmodelCompose)
                    implementation(libs.koin.compose.viewmodel)
                    // AppFeature is what the app gets from this module.
                    api(project(":navigation"))
                    implementation(project(":theme"))
                    implementation(project(":ui"))
                }
                commonTest.dependencies {
                    implementation(libs.kotlin.test)
                }
            }
        }

        compose.resources {
            packageOfResClass = "$pack.resources"
        }
    """

    private fun icon() = """
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:width="24dp"
            android:height="24dp"
            android:viewportWidth="24"
            android:viewportHeight="24">
            <path
                android:fillColor="#FF000000"
                android:pathData="M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z" />
        </vector>
    """

    private fun strings(text: String, details: String, show: String, hide: String) = """
        <resources>
            <string name="${key}_title">$title</string>
            <string name="${key}_text">$text</string>
            <string name="${key}_details">$details</string>
            <string name="${key}_show">$show</string>
            <string name="${key}_hide">$hide</string>
        </resources>
    """

    private fun feature() = """
        package $pack

        import kotlinx.serialization.Serializable
        import $base.feature.FeatureModule
        import $base.navigation.AppFeature
        import $base.navigation.MenuEntry
        import $base.navigation.page
        import $pack.di.${Modules.camelCase(name)}Module
        import $pack.resources.Res
        import $pack.resources.${key}_title
        import $pack.resources.ic_$key

        @Serializable
        data object ${type}Page

        /** The whole module in one value; `InstalledFeatures.kt` lists it. */
        val ${Modules.camelCase(name)}Feature = AppFeature(
            module = FeatureModule(id = "$name", version = "1.0.0", koinModules = listOf(${Modules.camelCase(name)}Module)),
            pages = listOf(page<${type}Page> { _, _ -> ${type}Screen() }),
            menu = listOf(MenuEntry(${type}Page, Res.string.${key}_title, Res.drawable.ic_$key)),
        )
    """

    private fun screen() = """
        package $pack

        import androidx.compose.foundation.layout.Column
        import androidx.compose.material3.Button
        import androidx.compose.material3.Text
        import androidx.compose.runtime.Composable
        import androidx.compose.runtime.getValue
        import androidx.lifecycle.compose.collectAsStateWithLifecycle
        import org.jetbrains.compose.resources.stringResource
        import org.koin.compose.viewmodel.koinViewModel
        import $pack.resources.Res
        import $pack.resources.${key}_details
        import $pack.resources.${key}_hide
        import $pack.resources.${key}_show
        import $pack.resources.${key}_text
        import $pack.resources.${key}_title
        import $base.ui.ScreenBody
        import $base.ui.ScreenHeader

        @Composable
        internal fun ${type}Screen() {
            val model: ${type}ViewModel = koinViewModel()
            val showsDetails by model.showsDetails.collectAsStateWithLifecycle()

            Column {
                ScreenHeader(stringResource(Res.string.${key}_title))
                ScreenBody {
                    Text(stringResource(Res.string.${key}_text))
                    if (showsDetails) Text(stringResource(Res.string.${key}_details))
                    Button(onClick = model::toggleDetails) {
                        Text(stringResource(if (showsDetails) Res.string.${key}_hide else Res.string.${key}_show))
                    }
                }
            }
        }
    """

    private fun viewModel() = """
        package $pack

        import androidx.lifecycle.ViewModel
        import kotlinx.coroutines.flow.MutableStateFlow
        import kotlinx.coroutines.flow.StateFlow
        import kotlinx.coroutines.flow.asStateFlow
        import kotlinx.coroutines.flow.update

        class ${type}ViewModel : ViewModel() {
            private val mutableShowsDetails = MutableStateFlow(false)
            val showsDetails: StateFlow<Boolean> = mutableShowsDetails.asStateFlow()

            fun toggleDetails() = mutableShowsDetails.update { !it }
        }
    """

    private fun koinModule() = """
        package $pack.di

        import org.koin.dsl.module
        import $pack.${type}ViewModel

        internal val ${Modules.camelCase(name)}Module = module {
            factory { ${type}ViewModel() }
        }
    """

    private fun test() = """
        package $pack

        import $base.navigation.AppFeatures
        import kotlin.test.Test
        import kotlin.test.assertEquals
        import kotlin.test.assertFalse
        import kotlin.test.assertTrue

        class ${type}Test {
            /** `AppFeatures` refuses a menu entry without a page and other half registrations. */
            @Test
            fun the_feature_is_complete() {
                val features = AppFeatures(${Modules.camelCase(name)}Feature.copy(startPage = ${type}Page))

                assertEquals(listOf("$name"), features.modules.map { it.id })
            }

            @Test
            fun the_details_open_and_close() {
                val model = ${type}ViewModel()
                assertFalse(model.showsDetails.value)

                model.toggleDetails()
                assertTrue(model.showsDetails.value)

                model.toggleDetails()
                assertFalse(model.showsDetails.value)
            }
        }
    """

    companion object {
        /** Name of the folder and, with `_` for `-`, of the last part of the package. */
        fun checkName(name: String) {
            if (!Regex("""[a-z][a-z0-9]*(-[a-z][a-z0-9]*)*""").matches(name) || name.length > 40) {
                throw SetupError("'$name' is not a module name: small letters, digits and single '-' between words, 40 characters at most")
            }
            // `baseFeature` is the shell's own; InstalledFeatures.kt would mean the new module by it without a word.
            if (name == "base") throw SetupError("'base' cannot be the name of a module: the app has a baseFeature of its own")
            if (name in UNUSABLE || name in Regions.RESERVED) throw SetupError("'$name' cannot be the name of a module")
        }

        /**
         * Words that cannot be part of a package name: those of Kotlin and Java, names of folders that `.gitignore` leaves out,
         * and names Windows keeps for devices.
         */
        val UNUSABLE = (
            "abstract as assert boolean break byte case catch char class const continue default do double else enum extends " +
                "false final finally float for fun goto if implements import in instanceof int interface is long native new null " +
                "object package private protected public return short static strictfp super switch synchronized this throw " +
                "throws transient true try typealias typeof val var void volatile when while " +
                "build captures deriveddata pods xcuserdata " +
                "aux con nul prn com1 com2 com3 com4 com5 com6 com7 com8 com9 lpt1 lpt2 lpt3 lpt4 lpt5 lpt6 lpt7 lpt8 lpt9"
            ).split(" ").toSet()
    }
}
