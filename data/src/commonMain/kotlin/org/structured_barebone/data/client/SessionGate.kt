package org.structured_barebone.data.client

import kotlinx.coroutines.flow.StateFlow

/**
 * Registered in Koin by a feature that has something to settle between signing in and the pages, such as the
 * organisation to work in. Until then [GuestAccess] goes on treating the user as a guest, so the page a guest has signed
 * in from does not load for a user the server cannot place yet.
 *
 * @property openedSession the session whose pages have been opened. It stays when the user settles it anew.
 */
class SessionGate(val openedSession: StateFlow<Long?>)
