package org.structured_barebone.cmp_project

import android.content.res.Resources
import org.structured_barebone.shared.model.AppLanguage
import java.util.Locale

/**
 * The system language is read every time: the user can change it while the process lives on. It is the language chosen for
 * this app in the system settings (Android 13 and later), or else that of the device.
 */
actual fun applyAppLocale(language: AppLanguage) {
    Locale.setDefault(language.tag?.let(Locale::forLanguageTag) ?: Resources.getSystem().configuration.locales[0])
}
