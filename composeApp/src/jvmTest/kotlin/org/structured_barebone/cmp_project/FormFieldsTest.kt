package org.structured_barebone.cmp_project

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.input.ImeAction
import org.structured_barebone.shared.model.AppError
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.ErrorKind
import org.structured_barebone.shared.model.FormErrors
import org.structured_barebone.shared.model.TextCodes
import org.structured_barebone.shared.model.toFormErrors
import org.structured_barebone.theme.AppTheme
import org.structured_barebone.ui.AppTextField
import org.structured_barebone.ui.CheckboxField
import org.structured_barebone.ui.ChoiceField
import org.structured_barebone.ui.Form
import org.structured_barebone.ui.FormErrorLine
import org.structured_barebone.ui.MultilineTextField
import org.structured_barebone.ui.NumberTextField
import org.structured_barebone.ui.PasswordTextField
import org.structured_barebone.ui.ScreenBody
import org.structured_barebone.ui.SubmitButton
import org.structured_barebone.ui.errorText
import org.structured_barebone.ui.fieldErrorText
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shared form fields: keyboard, errors of the server and what screen readers and password managers are told. */
@OptIn(ExperimentalTestApi::class)
class FormFieldsTest {
    private val originalLocale = Locale.getDefault()

    @BeforeTest
    fun setUp() = Locale.setDefault(Locale.ENGLISH)

    @AfterTest
    fun tearDown() = Locale.setDefault(originalLocale)

    private fun DesktopComposeUiTest.show(content: @Composable () -> Unit) =
        setContent { AppTheme { Surface { ScreenBody { content() } } } }

    /** The window as the user sees it; an open menu is a root of its own on top. */
    private fun DesktopComposeUiTest.shot(name: String) {
        val file = File("build/ui-shots/$name.png").also { it.parentFile.mkdirs() }
        ImageIO.write(onAllNodes(isRoot())[0].captureToImage().toAwtImage(), "png", file)
    }

    private fun saysError(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.Error, text)

    private val hasNoError = SemanticsMatcher.keyNotDefined(SemanticsProperties.Error)

    /** A form with every kind of field, as a feature would write it. */
    private inner class SampleForm {
        var title by mutableStateOf("")
        var price by mutableStateOf("")
        var note by mutableStateOf("")
        var color by mutableStateOf<String?>(null)
        var confirmed by mutableStateOf(false)
        var errors by mutableStateOf(FormErrors())
        var submitted = 0

        @Composable
        fun Content() = Column {
            Form(onSubmit = { submitted++ }) {
                AppTextField(title, { title = it; errors = errors.edited("title") }, "Title", error = fieldErrorText(errors, "title"))
                NumberTextField(price, { price = it; errors = errors.edited("price") }, "Price", error = fieldErrorText(errors, "price"), maxFractionDigits = 2)
                ChoiceField(listOf("Red", "Green"), color, { color = it }, "Color", { it }, error = fieldErrorText(errors, "color"))
                MultilineTextField(note, { note = it }, "Note", error = fieldErrorText(errors, "note"))
                CheckboxField(confirmed, { confirmed = it }, "I have checked this", error = fieldErrorText(errors, "confirmed"))
                AppTextField("", {}, "Last", imeAction = ImeAction.Done)
            }
            errors.general?.let { FormErrorLine(errorText(it)) }
        }
    }

    private fun refused(vararg fields: String) = AppError(
        ErrorKind.VALIDATION,
        code = "validation.failed",
        fieldErrors = fields.associateWith { listOf("Text of the server") },
    )

    @Test
    fun a_refused_request_marks_the_right_fields_and_an_edit_clears_them() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }

        form.errors = refused("price", "color", "confirmed").toFormErrors("title", "price", "color", "note", "confirmed")
        waitForIdle()

        listOf("Price", "Color", "I have checked this").forEach { onNodeWithText(it).assert(saysError("Check this value.")) }
        listOf("Title", "Note").forEach { onNodeWithText(it).assert(hasNoError) }
        onAllNodesWithText("Text of the server", substring = true).assertCountEquals(0)
        shot("form-errors")

        onNodeWithText("Price").performTextInput("5")
        onNodeWithText("Price").assert(hasNoError)
        onNodeWithText("Color").assert(saysError("Check this value."))
    }

    @Test
    fun an_error_of_a_field_the_form_does_not_have_is_shown_in_the_general_line() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }

        form.errors = refused("title", "expectedVersion").toFormErrors("title", "price")
        waitForIdle()

        onNodeWithText("Title").assert(saysError("Check this value."))
        onNodeWithText("Some of the information is not valid. Check it and try again.")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
    }

    @Test
    fun a_missing_value_and_an_unknown_code_have_a_text() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }

        form.errors = FormErrors(mapOf("title" to CodedText(TextCodes.FIELD_REQUIRED), "price" to CodedText("validation.not_listed")))
        waitForIdle()

        onNodeWithText("Title").assert(saysError("This field is required."))
        onNodeWithText("Price").assert(saysError("Check this value."))
    }

    @Test
    fun enter_submits_from_a_single_line_field_only() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }

        onNodeWithText("Title").performClick().performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, form.submitted)
        onNodeWithText("Price").performClick().performKeyInput { pressKey(Key.NumPadEnter) }
        assertEquals(2, form.submitted)

        onNodeWithText("Note").performClick().performKeyInput { pressKey(Key.Enter) }
        assertEquals("\n", form.note)
        assertEquals(2, form.submitted)
    }

    @Test
    fun the_action_key_of_a_software_keyboard_moves_on_and_submits_from_the_last_field() =
        runDesktopComposeUiTest(width = 420, height = 800) {
            val form = SampleForm()
            show { form.Content() }

            onNodeWithText("Title").performClick().performImeAction()
            onNodeWithText("Price").assertIsFocused()
            assertEquals(0, form.submitted)

            onNodeWithText("Last").performClick().performImeAction()
            assertEquals(1, form.submitted)
        }

    @Test
    fun tab_moves_through_the_fields_and_never_into_the_text() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }

        onNodeWithText("Title").performClick().performKeyInput { pressKey(Key.Tab) }
        onNodeWithText("Price").assertIsFocused()

        onNodeWithText("Note").performClick().performKeyInput { pressKey(Key.Tab) }
        onNodeWithText("I have checked this").assertIsFocused()
        assertEquals("", form.note)

        onNodeWithText("Note").performClick().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        onNodeWithText("Color").assertIsFocused()
    }

    @Test
    fun enter_on_the_show_button_of_a_password_does_not_submit() = runDesktopComposeUiTest(width = 420, height = 800) {
        var submitted = 0
        show { Form({ submitted++ }) { PasswordTextField("secret", {}, "Password") } }

        onNodeWithText("Password").performClick().performKeyInput { pressKey(Key.Tab) }
        onNodeWithText("Show").assertIsFocused().performKeyInput { pressKey(Key.Enter) }

        onNodeWithText("Hide").assertExists()
        assertEquals(0, submitted)
        onNodeWithText("Password").performClick().performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, submitted)
    }

    @Test
    fun the_submit_button_keeps_its_focus_and_its_name_while_a_request_runs() = runDesktopComposeUiTest(width = 420, height = 800) {
        var submitting by mutableStateOf(false)
        var submitted = 0
        show {
            SubmitButton("Save", submitting) {
                submitted++
                submitting = true
            }
        }
        val button = onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        button.requestFocus().performKeyInput { pressKey(Key.Enter) }

        button.assertIsFocused().assertIsNotEnabled().assertContentDescriptionEquals("Save")
        shot("form-submitting")
        button.performKeyInput { pressKey(Key.Enter) }
        button.performClick()
        assertEquals(1, submitted)

        submitting = false
        button.assertIsFocused().assertIsEnabled().assertTextContains("Save")
    }

    @Test
    fun a_number_is_typed_and_shown_with_the_separator_of_the_language() = runDesktopComposeUiTest(width = 420, height = 800) {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        val form = SampleForm()
        show { form.Content() }

        onNodeWithText("Price").performTextInput("1234,5")

        assertEquals("1234.5", form.price)
        onNodeWithText("Price").assertTextContains("1234,5")

        onNodeWithText("Price").performTextInput("x")
        assertEquals("1234.5", form.price)
        onNodeWithText("Price").performTextReplacement("1.234,56")
        assertEquals("1234.5", form.price)
        onNodeWithText("Price").performTextReplacement("1234.56")
        assertEquals("1234.56", form.price)
    }

    @Test
    fun a_choice_is_made_with_the_mouse_or_the_keyboard() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }

        onNodeWithText("Color").performClick()
        onNodeWithText("Green").performClick()
        assertEquals("Green", form.color)
        onNodeWithText("Red").assertDoesNotExist()
        onNodeWithText("Color").assertTextContains("Green")

        onNodeWithText("Color").performKeyInput { pressKey(Key.Enter) }
        shot("form-choice")
        onNodeWithText("Red").performClick()
        assertEquals("Red", form.color)
        assertEquals(0, form.submitted)
    }

    @Test
    fun the_whole_row_ticks_the_box() = runDesktopComposeUiTest(width = 420, height = 800) {
        val form = SampleForm()
        show { form.Content() }
        val box = onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and hasText("I have checked this"))

        box.assertIsOff().performClick().assertIsOn()
        assertEquals(true, form.confirmed)
    }

    @Test
    fun password_managers_are_told_what_a_field_is_for() = runDesktopComposeUiTest(width = 420, height = 800) {
        show {
            AppTextField("", {}, "User", contentType = ContentType.Username)
            PasswordTextField("", {}, "Password")
            PasswordTextField("", {}, "New password", contentType = ContentType.NewPassword)
            AppTextField("", {}, "Other")
            Button({}) { Text("Save") }
        }

        fun isFor(type: ContentType) = SemanticsMatcher.expectValue(SemanticsProperties.ContentType, type)
        onNodeWithText("User").assert(isFor(ContentType.Username))
        onNodeWithText("Password").assert(isFor(ContentType.Password))
        onNodeWithText("New password").assert(isFor(ContentType.NewPassword))
        onNodeWithText("Other").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentType))
    }
}
