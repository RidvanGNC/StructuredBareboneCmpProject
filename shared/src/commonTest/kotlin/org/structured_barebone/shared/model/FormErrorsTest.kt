package org.structured_barebone.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals

class FormErrorsTest {
    private val invalid = CodedText(TextCodes.FIELD_INVALID)

    private fun refused(vararg fields: String) = AppError(
        ErrorKind.VALIDATION,
        code = "validation.failed",
        fieldErrors = fields.associateWith { listOf("Text of the server") },
    )

    @Test
    fun a_refused_field_is_marked_by_its_name_in_the_request() {
        val errors = refused("email", "address.postCode", "items[0].name")
            .toFormErrors("email", "password", "address.postCode", "items[0].name", "items[1].name")

        assertEquals(FormErrors(mapOf("email" to invalid, "address.postCode" to invalid, "items[0].name" to invalid)), errors)
    }

    @Test
    fun an_error_of_an_unknown_field_goes_to_the_general_line() {
        val error = refused("email", "expectedVersion")

        assertEquals(FormErrors(mapOf("email" to invalid), general = error), error.toFormErrors("email"))
    }

    @Test
    fun an_error_without_fields_is_general() {
        val error = AppError(ErrorKind.TIMEOUT)

        assertEquals(FormErrors(general = error), error.toFormErrors("email"))
    }

    @Test
    fun the_code_of_a_field_says_more_than_the_general_text() {
        val tooShort = CodedText("validation.min_length", 12)
        val error = refused("password", "email").copy(fieldCodes = mapOf("password" to tooShort))

        assertEquals(FormErrors(mapOf("password" to tooShort, "email" to invalid)), error.toFormErrors("email", "password"))
    }

    @Test
    fun editing_a_field_clears_its_error_and_the_general_one_only() {
        val errors = FormErrors(mapOf("email" to invalid, "name" to invalid), general = AppError(ErrorKind.TIMEOUT))

        assertEquals(FormErrors(mapOf("name" to invalid)), errors.edited("email"))
    }
}
