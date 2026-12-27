package org.structured_barebone.packages.sample.data

/** Fixture record of the sample list; not a product model. */
internal data class SampleRecord(val id: Int, val title: String, val open: Boolean)

/** What the sample list can ask for: search text, one filter and the sort order. */
internal data class SampleRecordQuery(
    val text: String = "",
    val openOnly: Boolean = false,
    val newestFirst: Boolean = true,
)
