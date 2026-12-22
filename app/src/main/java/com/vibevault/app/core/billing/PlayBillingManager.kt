package com.vibevault.app.core.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.vibevault.app.core.entitlement.EntitlementManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Connection / product availability of Google Play Billing for the VibeVault Pro subscription. */
enum class BillingAvailability {
    NOT_CONNECTED,
    CONNECTING,
    READY,
    /** Play Store missing, billing unsupported, or sideloaded build without Play services. */
    UNAVAILABLE
}

data class BillingStatus(
    val availability: BillingAvailability = BillingAvailability.NOT_CONNECTED,
    /** True when the Play Console has published [PlayBillingManager.PRO_SUBSCRIPTION_PRODUCT_ID]. */
    val productPublished: Boolean = false,
    val purchasePending: Boolean = false,
    val proOwned: Boolean = false,
    val message: String = PlayBillingCopy.IDLE
)

/** User-facing billing status copy (kept pure for unit tests). */
object PlayBillingCopy {
    const val IDLE = "VibeVault Pro checkout is handled securely by Google Play."
    const val CONNECTING = "Connecting to Google Play…"
    const val READY = "Google Play is ready. Tap Get VibeVault Pro to subscribe."
    const val NOT_PUBLISHED = "VibeVault Pro isn't available for purchase yet — Play Store products aren't published. Admin Free access stays unlocked."
    const val UNAVAILABLE = "Google Play Billing isn't available on this device or install. Admin Free access stays unlocked."
    const val PENDING = "Your purchase is pending. VibeVault Pro unlocks once Google Play confirms payment."
    const val PURCHASED = "VibeVault Pro is active. Thank you!"
    const val CANCELED = "Checkout canceled. Nothing was charged."
    const val ALREADY_OWNED = "VibeVault Pro is already active on this Google Play account."
    const val ERROR = "Google Play couldn't complete checkout. Please try again later."

    /** Pure mapping from purchase states to entitlement: only PURCHASED grants; PENDING never grants. */
    fun grantsPro(purchaseState: Int, products: List<String>, productId: String): Boolean =
        purchaseState == Purchase.PurchaseState.PURCHASED && productId in products

    fun isPending(purchaseState: Int, products: List<String>, productId: String): Boolean =
        purchaseState == Purchase.PurchaseState.PENDING && productId in products
}

/**
 * Google Play Billing 9.2.1 (Java `billing` artifact; the `billing-ktx` 9.2.1 artifact is built with Kotlin 2.2/2.3 metadata and cannot be read by this project's Kotlin 2.0.21 compiler) integration for the VibeVault Pro subscription.
 *
 * - Single [BillingClient] with pending purchases enabled and automatic service reconnection.
 * - Re-queries existing SUBS purchases on every successful connection and on [refreshPurchases] (call from onResume).
 * - Fails soft everywhere: sideloaded / unconfigured builds, missing Play Store, or unpublished products
 *   only update [status]; they never crash and never touch Admin Free access.
 * - Client-side acknowledgement is a stop-gap until server-side verification (subscriptionsv2 + RTDN) exists.
 */
class PlayBillingManager(
    context: Context,
    private val entitlementManager: EntitlementManager
) : PurchasesUpdatedListener {

    private val appContext = context.applicationContext
    private val _status = MutableStateFlow(BillingStatus())
    val status: StateFlow<BillingStatus> = _status.asStateFlow()

    private var proDetails: ProductDetails? = null
    private var connecting = false

    private val billingClient: BillingClient? = runCatching {
        BillingClient.newBuilder(appContext)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .enablePrepaidPlans()
                    .build()
            )
            .enableAutoServiceReconnection()
            .build()
    }.getOrNull()

    /** Connects (idempotent) and refreshes owned purchases + product availability. */
    @Synchronized
    fun start() {
        val client = billingClient ?: run {
            update(BillingAvailability.UNAVAILABLE, message = PlayBillingCopy.UNAVAILABLE)
            return
        }
        if (client.isReady) {
            refreshPurchases()
            queryProduct()
            return
        }
        if (connecting) return
        connecting = true
        update(BillingAvailability.CONNECTING, message = PlayBillingCopy.CONNECTING)
        val started = runCatching {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    synchronized(this@PlayBillingManager) { connecting = false }
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        update(BillingAvailability.READY)
                        refreshPurchases()
                        queryProduct()
                    } else {
                        update(BillingAvailability.UNAVAILABLE, productPublished = false, message = PlayBillingCopy.UNAVAILABLE)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    synchronized(this@PlayBillingManager) { connecting = false }
                    // enableAutoServiceReconnection reconnects on the next API call.
                    if (_status.value.availability == BillingAvailability.READY) {
                        update(BillingAvailability.NOT_CONNECTED)
                    }
                }
            })
        }.isSuccess
        if (!started) {
            connecting = false
            update(BillingAvailability.UNAVAILABLE, message = PlayBillingCopy.UNAVAILABLE)
        }
    }

    /** Re-queries owned subscriptions (e.g. on Activity onResume). Safe when disconnected. */
    fun refreshPurchases() {
        val client = billingClient ?: return
        if (!client.isReady) return
        runCatching {
            client.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
            ) { result, purchases ->
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    applyPurchases(purchases, fromQuery = true)
                }
            }
        }
    }

    private fun queryProduct() {
        val client = billingClient ?: return
        if (!client.isReady) return
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRO_SUBSCRIPTION_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build()
                )
            )
            .build()
        runCatching {
            client.queryProductDetailsAsync(params) { result, detailsResult ->
                val details = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    detailsResult.productDetailsList.firstOrNull { it.productId == PRO_SUBSCRIPTION_PRODUCT_ID }
                } else null
                proDetails = details
                val current = _status.value
                if (current.proOwned) {
                    update(BillingAvailability.READY, productPublished = details != null, message = PlayBillingCopy.PURCHASED)
                } else if (details != null) {
                    update(BillingAvailability.READY, productPublished = true, message = PlayBillingCopy.READY)
                } else {
                    update(BillingAvailability.READY, productPublished = false, message = PlayBillingCopy.NOT_PUBLISHED)
                }
            }
        }.onFailure {
            update(message = PlayBillingCopy.NOT_PUBLISHED)
        }
    }

    /**
     * Launches the Google Play purchase sheet for VibeVault Pro. Returns false when checkout could not
     * be launched (status message explains why). Never throws.
     */
    fun launchProPurchase(activity: Activity?): Boolean {
        val client = billingClient
        if (client == null || activity == null) {
            update(message = PlayBillingCopy.UNAVAILABLE)
            return false
        }
        if (!client.isReady) {
            start()
            update(message = if (_status.value.availability == BillingAvailability.UNAVAILABLE) PlayBillingCopy.UNAVAILABLE else PlayBillingCopy.CONNECTING)
            return false
        }
        val details = proDetails
        val offerToken = details?.subscriptionOfferDetails?.firstOrNull()?.offerToken
        if (details == null || offerToken.isNullOrEmpty()) {
            update(productPublished = false, message = PlayBillingCopy.NOT_PUBLISHED)
            queryProduct()
            return false
        }
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .setOfferToken(offerToken)
                        .build()
                )
            )
            .build()
        val result = runCatching { client.launchBillingFlow(activity, flowParams) }.getOrNull()
        return when (result?.responseCode) {
            BillingClient.BillingResponseCode.OK -> true
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                refreshPurchases()
                update(message = PlayBillingCopy.ALREADY_OWNED)
                false
            }
            else -> {
                update(message = PlayBillingCopy.ERROR)
                false
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> applyPurchases(purchases.orEmpty(), fromQuery = false)
            BillingClient.BillingResponseCode.USER_CANCELED -> update(message = PlayBillingCopy.CANCELED)
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                refreshPurchases()
                update(message = PlayBillingCopy.ALREADY_OWNED)
            }
            else -> update(message = PlayBillingCopy.ERROR)
        }
    }

    private fun applyPurchases(purchases: List<Purchase>, fromQuery: Boolean) {
        val owned = purchases.filter { BillingCopySafe.grants(it) }
        val pending = purchases.any {
            PlayBillingCopy.isPending(it.purchaseState, it.productsList.map { product -> product.productId }, PRO_SUBSCRIPTION_PRODUCT_ID)
        }
        owned.filter { !it.isAcknowledged }.forEach { purchase ->
            runCatching {
                billingClient?.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                ) { /* retried on next refresh if it fails */ }
            }
        }
        when {
            owned.isNotEmpty() -> {
                entitlementManager.setProBundleActive(true)
                _status.value = _status.value.copy(proOwned = true, purchasePending = false, message = PlayBillingCopy.PURCHASED)
            }
            pending -> _status.value = _status.value.copy(purchasePending = true, message = PlayBillingCopy.PENDING)
            fromQuery && _status.value.proOwned -> {
                // Previously owned subscription no longer active (expired / revoked).
                entitlementManager.setProBundleActive(false)
                _status.value = _status.value.copy(proOwned = false)
            }
        }
    }

    private object BillingCopySafe {
        fun grants(p: Purchase): Boolean =
            PlayBillingCopy.grantsPro(p.purchaseState, p.productsList.map { it.productId }, PRO_SUBSCRIPTION_PRODUCT_ID)
    }

    private fun update(
        availability: BillingAvailability = _status.value.availability,
        productPublished: Boolean = _status.value.productPublished,
        message: String = _status.value.message
    ) {
        _status.value = _status.value.copy(availability = availability, productPublished = productPublished, message = message)
    }

    fun endConnection() {
        runCatching { billingClient?.endConnection() }
    }

    companion object {
        /** Play Console subscription product id for VibeVault Pro (to be created before launch). */
        const val PRO_SUBSCRIPTION_PRODUCT_ID = "vibevault_pro"
    }
}
