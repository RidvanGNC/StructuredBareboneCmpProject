package org.structured_barebone.data.model

/** Fixture record of the template screen; not a product model. */
data class SampleRecord(val id: Int, val title: String, val open: Boolean)

/** What the sample list can ask for: search text, one filter and the sort order. */
data class SampleRecordQuery(
    val text: String = "",
    val openOnly: Boolean = false,
    val newestFirst: Boolean = true,
)
