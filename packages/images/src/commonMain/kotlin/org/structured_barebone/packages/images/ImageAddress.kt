package org.structured_barebone.packages.images

/**
 * Where an image comes from.
 *
 * @property url absolute address, for example the `downloadUrl` of an API answer or `AppConfig.url("/files/1")`.
 * @property key name of the content, for example file id and version. The image is stored under it, so it has to change
 * with the content, and it must not contain a secret. Without a key an address without a query is its own key; one with
 * a query is kept in memory only, because the query may be a signature or may select the content.
 * @property renew gives a new address when the server refuses this one with 403, which is how a signed address expires.
 * It is asked at most once per attempt to show the image, on a background thread; null when there is no other address.
 */
class ImageAddress(
    val url: String,
    val key: String? = null,
    val renew: (suspend () -> String?)? = null,
)
