package fr.amorin.gorritoid.ui

import fr.amorin.gorritoid.data.Filter
import fr.amorin.gorritoid.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class FiltersTest {
    @Test
    fun anonymousUsersOnlyGetPublicQueries() {
        val s = Settings(filters = Settings.DEFAULT_FILTERS + Filter("Neutron", "project:openstack/neutron"))
        assertEquals(listOf("Neutron"), effectiveFilters(s, authenticated = false).map { it.name })
        assertEquals(4, effectiveFilters(s, authenticated = true).size)
        assertEquals(Settings.ANONYMOUS_FILTERS, effectiveFilters(Settings(), authenticated = false))
    }

    @Test
    fun filtersRoundTripThroughText() {
        val text = formatFilters(Settings.DEFAULT_FILTERS)
        assertEquals(Settings.DEFAULT_FILTERS + Filter("A", "b = c"), parseFilters(text + "\nbroken line\n = nothing\nA = b = c"))
    }
}
