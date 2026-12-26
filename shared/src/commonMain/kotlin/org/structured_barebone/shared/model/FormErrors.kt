package org.structured_barebone.shared.model

/**
 * What is wrong with a form, as data for the state of a ViewModel.
 *
 * @property fields the refused fields by the name they have in the request body, from the server ([toFormErrors]) or
 * from a check in the app: `FormErrors(mapOf("title" to CodedText(TextCodes.FIELD_REQUIRED)))`.
 * @property general an error that belongs to no field of the form.
 */
data class FormErrors(val fields: Map<String, CodedText> = emptyMap(), val general: AppError? = null) {
    /** Call it when the user edits [field]: its error is outdated, and so is the general one. */
    fun edited(field: String): FormErrors = FormErrors(fields - field)
}

/**
 * Splits a failed request over the form. [fields] are all request names the form has a field for; an error of any other
 * field goes into the general line, so that none is lost. A field without a code from the server says
 * [TextCodes.FIELD_INVALID]: the message of the server is in one language only and never shown.
 */
fun AppError.toFormErrors(vararg fields: String): FormErrors {
    val refused = fieldErrors.keys + fieldCodes.keys
    val shown = refused.filter { it in fields }.associateWith { fieldCodes[it] ?: CodedText(TextCodes.FIELD_INVALID) }
    return FormErrors(shown, general = takeIf { shown.isEmpty() || shown.size < refused.size })
}
