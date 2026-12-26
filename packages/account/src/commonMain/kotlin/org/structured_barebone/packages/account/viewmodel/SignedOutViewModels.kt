package org.structured_barebone.packages.account.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.structured_barebone.packages.account.data.AccountRepository
import org.structured_barebone.packages.account.data.MailedCode
import org.structured_barebone.packages.account.session.AccountTexts
import org.structured_barebone.shared.model.AppMessage
import org.structured_barebone.shared.model.AppMessages
import org.structured_barebone.shared.model.CodedText
import org.structured_barebone.shared.model.MessageSeverity
import org.structured_barebone.shared.model.Result

internal class RegisterViewModel(email: String, private val accounts: AccountRepository) : FormViewModel() {
    override val fields = listOf(Fields.EMAIL, Fields.PASSWORD)

    init {
        edit(Fields.EMAIL, email)
    }

    override fun check(form: FormState) = checkNewPassword(form, Fields.PASSWORD)

    override suspend fun send(form: FormState) = accounts.register(form[Fields.EMAIL], form[Fields.PASSWORD])
}

/** @param email where a new message goes when the user asks for one. */
internal class ConfirmEmailViewModel(
    private val email: String,
    private val accounts: AccountRepository,
    private val messages: AppMessages,
) : FormViewModel() {
    private var resending: Job? = null

    override val fields = listOf(Fields.TOKEN)

    override fun check(form: FormState) = checkMailedCode(form)

    override suspend fun send(form: FormState) = accounts.confirmEmail(form.mailedCode())

    override fun onAccepted() = messages.post(AppMessage.success(AccountTexts.EMAIL_CONFIRMED))

    fun resend() {
        if (resending?.isActive == true) return
        resending = viewModelScope.launch {
            messages.post(
                when (val result = accounts.resendConfirmation(email)) {
                    is Result.Success -> AppMessage(MessageSeverity.INFO, CodedText(AccountTexts.CONFIRMATION_RESENT))
                    is Result.Error -> AppMessage(MessageSeverity.ERROR, result.error)
                },
            )
        }
    }
}

internal class ForgotPasswordViewModel(email: String, private val accounts: AccountRepository) : FormViewModel() {
    override val fields = listOf(Fields.EMAIL)

    init {
        edit(Fields.EMAIL, email)
    }

    override suspend fun send(form: FormState) = accounts.forgotPassword(form[Fields.EMAIL])
}

internal class ResetPasswordViewModel(
    private val accounts: AccountRepository,
    private val messages: AppMessages,
) : FormViewModel() {
    override val fields = listOf(Fields.TOKEN, Fields.NEW_PASSWORD)

    override fun check(form: FormState) = checkMailedCode(form) + checkNewPassword(form, Fields.NEW_PASSWORD)

    override suspend fun send(form: FormState) = accounts.resetPassword(form.mailedCode(), form[Fields.NEW_PASSWORD])

    override fun onAccepted() = messages.post(AppMessage.success(AccountTexts.PASSWORD_CHANGED))
}

private fun checkMailedCode(form: FormState): Map<String, CodedText> =
    if (MailedCode.read(form[Fields.TOKEN]) != null) emptyMap() else mapOf(Fields.TOKEN to CodedText(AccountTexts.CODE_UNREADABLE))

private fun FormState.mailedCode(): MailedCode = checkNotNull(MailedCode.read(this[Fields.TOKEN]))
