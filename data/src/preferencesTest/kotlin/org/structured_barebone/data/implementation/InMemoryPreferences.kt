package org.structured_barebone.data.implementation

import java.util.prefs.AbstractPreferences
import java.util.prefs.BackingStoreException

/** Preferences tree that lives only in the test, so no test touches the real node of the user. */
class InMemoryPreferences private constructor(parent: InMemoryPreferences?, name: String) : AbstractPreferences(parent, name) {
    private val values = mutableMapOf<String, String>()
    private val children = mutableMapOf<String, InMemoryPreferences>()

    /** Simulates a store whose content cannot be read. */
    var unreadable = false

    constructor() : this(null, "")

    override fun putSpi(key: String, value: String) {
        values[key] = value
    }

    override fun getSpi(key: String): String? = values[key]

    override fun removeSpi(key: String) {
        values.remove(key)
    }

    override fun removeNodeSpi() {
        (parent() as InMemoryPreferences).children.remove(name())
    }

    override fun keysSpi(): Array<String> = values.keys.toTypedArray()

    override fun childrenNamesSpi(): Array<String> {
        if (unreadable) throw BackingStoreException("unreadable")
        return children.keys.toTypedArray()
    }

    override fun childSpi(name: String): AbstractPreferences = children.getOrPut(name) { InMemoryPreferences(this, name) }

    override fun syncSpi() = Unit

    override fun flushSpi() = Unit
}
