package org.structured_barebone.data.client

import kotlin.test.Test
import kotlin.test.assertFailsWith

/** A wrong address would send every link of another host or of the whole web into the app, so it stops the start. */
class LinkAddressTest {
    @Test
    fun a_host_name_and_a_scheme_of_its_own_are_accepted() {
        AppConfig()
        AppConfig(linkHost = "app.example.invalid", linkScheme = "exampleapp")
        AppConfig(linkHost = "links-2.example.invalid", linkScheme = "org.example.app-1")
    }

    @Test
    fun anything_else_is_refused() {
        for (host in listOf("", "https://app.example.invalid", "app.example.invalid/x", "app.example.invalid:8443", "App.example.invalid", "*.example.invalid", "localhost")) {
            assertFailsWith<IllegalArgumentException>(host) { AppConfig(linkHost = host) }
        }
        for (scheme in listOf("", "https", "http", "exampleapp://", "ExampleApp", "1app", "my app")) {
            assertFailsWith<IllegalArgumentException>(scheme) { AppConfig(linkScheme = scheme) }
        }
    }
}
