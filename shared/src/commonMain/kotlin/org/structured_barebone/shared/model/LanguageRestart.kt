package org.structured_barebone.shared.model

/** True where the system reads the app language only at launch, so a newly picked language needs a restart. */
expect val languageChangeNeedsRestart: Boolean
