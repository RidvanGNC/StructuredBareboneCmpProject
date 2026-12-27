package org.structured_barebone.tools.setup.product

import org.structured_barebone.tools.setup.ProjectFiles

/** Every spelling of the name of this template, and what a product has in its place. */
class TemplateNames(product: Product) {
    private val replacements: Map<String, String> = mapOf(
        // Apple does not allow '_' in a bundle id.
        "org.structured-barebone.cmp-project" to product.id.replace('_', '-'),
        "org.structured_barebone.cmp_project" to "${product.id}.$APP_PACKAGE",
        "org/structured_barebone/cmp_project" to "${product.id.replace('.', '/')}/$APP_PACKAGE",
        "org.structured_barebone" to product.id,
        "org/structured_barebone" to product.id.replace('.', '/'),
        "cmp_project" to APP_PACKAGE,
        "StructuredBareboneCmpProject" to product.codeName,
        "StructuredBarebone" to product.codeName,
        "Structured Barebone CMP Project" to product.name,
        "Structured Barebone CMP" to product.name,
        "Structured Barebone" to product.name,
        "structured-barebone" to product.slug,
        "structured_barebone" to product.slug.replace('-', '_'),
        "structuredbarebone" to product.slug.replace("-", ""),
        // The name under which the weekly maintenance keeps its record; two projects on a computer must not share it.
        "cmp-base" to product.slug,
    )
    // One pass and the longest name first, so a replacement is never replaced again.
    private val pattern = Regex(replacements.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) })

    fun replaceIn(files: ProjectFiles) {
        files.texts().forEach { (path, text) -> files.write(path, replaceIn(text)) }
        files.paths.forEach { files.rename(it, replaceIn(it)) }
    }

    private fun replaceIn(text: String) = pattern.replace(text) { replacements.getValue(it.value) }

    companion object {
        /** The package of the app shell below the id. `app` is taken: it is the Android namespace of `:composeApp`. */
        private const val APP_PACKAGE = "application"

        private val ANY_SPELLING = Regex("""barebone|cmp[^a-z0-9\n]{0,3}project|cmp-base""", RegexOption.IGNORE_CASE)

        fun isIn(text: String): Boolean = ANY_SPELLING.containsMatchIn(text)

        /** Places where the name is left, as `path` or `path:line: text`. Files that are not text are searched byte by byte. */
        fun findIn(files: ProjectFiles): List<String> = files.paths.flatMap { path ->
            val lines = files.textOrNull(path)?.lines()
            listOfNotNull(path.takeIf(::isIn)) + when {
                lines != null -> lines.withIndex().filter { isIn(it.value) }.map { "$path:${it.index + 1}: ${it.value.trim()}" }
                isIn(files.bytes(path).toString(Charsets.ISO_8859_1)) -> listOf("$path (not text)")
                else -> emptyList()
            }
        }
    }
}
