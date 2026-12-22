package com.vibevault.app.core.billing

import com.android.billingclient.api.Purchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayBillingCopyTest {

    private val id = PlayBillingManager.PRO_SUBSCRIPTION_PRODUCT_ID

    @Test
    fun onlyPurchasedStateForProProductGrantsPro() {
        assertTrue(PlayBillingCopy.grantsPro(Purchase.PurchaseState.PURCHASED, listOf(id), id))
        assertFalse(PlayBillingCopy.grantsPro(Purchase.PurchaseState.PENDING, listOf(id), id))
        assertFalse(PlayBillingCopy.grantsPro(Purchase.PurchaseState.UNSPECIFIED_STATE, listOf(id), id))
        assertFalse(PlayBillingCopy.grantsPro(Purchase.PurchaseState.PURCHASED, listOf("other_product"), id))
    }

    @Test
    fun pendingPurchaseIsDetectedButNeverGrants() {
        assertTrue(PlayBillingCopy.isPending(Purchase.PurchaseState.PENDING, listOf(id), id))
        assertFalse(PlayBillingCopy.isPending(Purchase.PurchaseState.PURCHASED, listOf(id), id))
    }

    @Test
    fun statusCopyNeverClaimsAYouTubeBundleCheckout() {
        val all = listOf(
            PlayBillingCopy.IDLE, PlayBillingCopy.CONNECTING, PlayBillingCopy.READY, PlayBillingCopy.NOT_PUBLISHED,
            PlayBillingCopy.UNAVAILABLE, PlayBillingCopy.PENDING, PlayBillingCopy.PURCHASED, PlayBillingCopy.CANCELED,
            PlayBillingCopy.ALREADY_OWNED, PlayBillingCopy.ERROR
        )
        all.forEach {
            assertFalse(it, it.contains("both benefits", ignoreCase = true))
            assertFalse(it, it.contains("bundle", ignoreCase = true))
        }
        assertTrue(PlayBillingCopy.NOT_PUBLISHED.contains("Admin Free"))
        assertEquals("vibevault_pro", id)
    }
}
