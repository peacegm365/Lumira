package io.github.qingying.presentation

import org.junit.Assert.*
import org.junit.Test

class AppTabTest {
    @Test fun featuredIsIncludedWithoutReplacingCustomizedTabs() {
        assertTrue(AppTab.FEATURED in AppTab.defaults)
        assertEquals(AppTab.defaults, AppTab.decode("HOME,FRIENDS,MESSAGES,PROFILE"))
        val customized = listOf(AppTab.HOME, AppTab.FEATURED, AppTab.PROFILE)
        assertEquals(customized, AppTab.decode(AppTab.encode(customized)))
    }

    @Test fun customizedOrderSurvivesSavingAndReloading() {
        val customized = listOf(AppTab.MESSAGES, AppTab.HOME, AppTab.FEATURED)
        assertEquals(customized, AppTab.decode(AppTab.encode(customized)))
        val order = AppTab.decodeOrder(null, customized)
        assertEquals(customized, order.take(3))
        assertEquals(AppTab.navigationTabs.toSet(), order.toSet())
        assertEquals(order, AppTab.decodeOrder(AppTab.encode(order), AppTab.defaults))
        assertEquals(listOf(AppTab.HOME, AppTab.MESSAGES, AppTab.FEATURED), AppTab.move(customized, AppTab.HOME, -1))
    }

    @Test fun customizationAlwaysLeavesAnAccessibleTab() {
        val single = listOf(AppTab.HOME)
        assertEquals(single, AppTab.toggle(single, AppTab.HOME))
        assertEquals(AppTab.defaults, AppTab.decode("removed-entry"))
        assertEquals(listOf(AppTab.MESSAGES, AppTab.HOME), AppTab.decode("MESSAGES,HOME,MESSAGES,removed-entry"))
        val five = AppTab.defaults
        assertEquals(five, AppTab.toggle(five, AppTab.COLLECTION))
    }
    @Test fun loggedOutNavigationHidesAccountOnlyTabsAndKeepsOrder() {
        assertEquals(listOf(AppTab.HOME, AppTab.FEATURED, AppTab.PROFILE), AppTab.visible(AppTab.defaults, false))
        assertEquals(AppTab.defaults, AppTab.visible(AppTab.defaults, true))
        assertEquals(listOf(AppTab.PROFILE), AppTab.visible(listOf(AppTab.MESSAGES, AppTab.FRIENDS), false))
    }
    @Test fun navigationKeepsFeaturedAndHidesLoggedOutAccountTabs() {
        assertEquals(listOf(AppTab.HOME, AppTab.FEATURED, AppTab.PROFILE),
            AppTab.visibleForSource(AppTab.defaults, false))
        assertEquals(AppTab.defaults, AppTab.visibleForSource(AppTab.defaults, true))
        assertEquals(listOf(AppTab.FEATURED),
            AppTab.visibleForSource(listOf(AppTab.FEATURED, AppTab.MESSAGES, AppTab.FRIENDS), false))
    }

    @Test fun removedBottomEntriesDoNotReturnFromSavedPreferences() {
        assertEquals(listOf(AppTab.HOME, AppTab.PROFILE), AppTab.decode("FOLLOWING,HOME,SEARCH,PROFILE,COLLECTION"))
        assertEquals(AppTab.navigationTabs.toSet(), AppTab.decodeOrder("FOLLOWING,SEARCH,COLLECTION", AppTab.defaults).toSet())
        assertEquals(AppTab.defaults, AppTab.toggle(AppTab.defaults, AppTab.FOLLOWING))
    }
    @Test fun crossPageTransitionsOnlyVisitTheOutgoingAndDestinationPages() {
        for ((from, target) in listOf(AppTab.HOME to AppTab.PROFILE, AppTab.PROFILE to AppTab.HOME, AppTab.FEATURED to AppTab.FRIENDS)) {
            val order = AppTab.adjacentOrder(AppTab.defaults, from, target)
            val start = order.indexOf(from)
            val end = order.indexOf(target)
            assertEquals(1, kotlin.math.abs(end - start))
            assertEquals(AppTab.defaults.indexOf(from), start)
            assertEquals(AppTab.defaults.toSet(), order.toSet())
            assertEquals(setOf(from, target), order.subList(minOf(start, end), maxOf(start, end) + 1).toSet())
        }
    }
}
