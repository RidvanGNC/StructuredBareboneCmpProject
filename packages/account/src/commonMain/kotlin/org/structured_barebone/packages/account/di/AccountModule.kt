package org.structured_barebone.packages.account.di

import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.structured_barebone.login.SignInContent
import org.structured_barebone.packages.account.AccountOptions
import org.structured_barebone.packages.account.data.AccountRepository
import org.structured_barebone.packages.account.session.AccountTexts
import org.structured_barebone.packages.account.session.SessionFarewell
import org.structured_barebone.packages.account.ui.AccountSignIn
import org.structured_barebone.packages.account.viewmodel.ChangePasswordViewModel
import org.structured_barebone.packages.account.viewmodel.ConfirmEmailViewModel
import org.structured_barebone.packages.account.viewmodel.DeleteAccountViewModel
import org.structured_barebone.packages.account.viewmodel.ForgotPasswordViewModel
import org.structured_barebone.packages.account.viewmodel.RegisterViewModel
import org.structured_barebone.packages.account.viewmodel.ResetPasswordViewModel
import org.structured_barebone.packages.account.viewmodel.SessionsViewModel

internal fun accountModule(options: AccountOptions): Module = module {
    single { SignInContent { AccountSignIn(options) } }
    single(named("account")) { AccountTexts.table }
    single { AccountRepository(get(), get()) }
    single { SessionFarewell(get(), get(), get()) }
    factory { (email: String) -> RegisterViewModel(email, get()) }
    factory { (email: String) -> ConfirmEmailViewModel(email, get(), get()) }
    factory { (email: String) -> ForgotPasswordViewModel(email, get()) }
    factory { ResetPasswordViewModel(get(), get()) }
    factory { ChangePasswordViewModel(get(), get()) }
    factory { SessionsViewModel(get(), get()) }
    factory { DeleteAccountViewModel(get(), get()) }
}
