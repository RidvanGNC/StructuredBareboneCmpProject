package org.structured_barebone.cmp_project

import org.structured_barebone.navigation.AppFeatures
import org.structured_barebone.packages.account.accountFeature
import org.structured_barebone.packages.device.deviceFeature
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

/** Two packages that both replace the way to sign in: the last one would win in silence, so the app does not start. */
class SignInPackagesTest {
    @Test
    fun an_app_with_accounts_and_device_keys_does_not_start() {
        for (features in listOf(listOf(accountFeature(), deviceFeature()), listOf(deviceFeature(), accountFeature()))) {
            val error = assertFailsWith<IllegalArgumentException> { AppFeatures(baseFeature, features) }
            assertContains(error.message!!, "The modules device and account cannot be in one app")
        }
    }
}
