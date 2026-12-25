package com.peekit.feature.settings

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
import com.peekit.core.data.billing.FreeTierPolicy
import com.peekit.core.data.prefs.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class BillingUiState(
    val connected: Boolean = false,
    val formattedPrice: String? = null,
    val purchasePending: Boolean = false,
    val isUnlocked: Boolean = false,
    val statusMessage: String? = null,
)

/**
 * Manages the one-time non-consumable `unlock_unlimited` Play Billing product.
 * - Price is always read from Google Play Billing (never hard-coded).
 * - Handles pending, cancelled, refunded, and restored purchases.
 * - Acknowledges purchases properly and caches offline unlock state in DataStore.
 */
@Singleton
class BillingManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
) : PurchasesUpdatedListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var productDetails: ProductDetails? = null

    private val _state = MutableStateFlow(BillingUiState())
    val state: StateFlow<BillingUiState> = _state

    private val billingClient: BillingClient by lazy {
        BillingClient.newBuilder(context)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .build()
    }

    fun startConnection() {
        if (billingClient.isReady) {
            queryProduct()
            restorePurchases()
            return
        }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    _state.update { it.copy(connected = true, statusMessage = null) }
                    queryProduct()
                    restorePurchases()
                } else {
                    _state.update {
                        it.copy(
                            connected = false,
                            statusMessage = "Google Play Billing unavailable right now. Offline unlocks remain active.",
                        )
                    }
                }
            }

            override fun onBillingServiceDisconnected() {
                _state.update { it.copy(connected = false) }
            }
        })
    }

    private fun queryProduct() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(FreeTierPolicy.UNLOCK_PRODUCT_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()

        billingClient.queryProductDetailsAsync(params) { result, queryResult ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                val details = queryResult.productDetailsList.firstOrNull()
                productDetails = details
                val price = details?.oneTimePurchaseOfferDetailsList?.firstOrNull()?.formattedPrice
                    ?: details?.oneTimePurchaseOfferDetails?.formattedPrice
                _state.update { it.copy(formattedPrice = price) }
            }
        }
    }

    fun launchUnlockFlow(activity: Activity) {
        val details = productDetails ?: run {
            startConnection()
            _state.update { it.copy(statusMessage = "Price not loaded from Google Play yet. Please try again.") }
            return
        }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()
        billingClient.launchBillingFlow(activity, params)
    }

    fun restorePurchases() {
        if (!billingClient.isReady) {
            startConnection()
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchaseList(purchases, isRestore = true)
            }
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases != null) handlePurchaseList(purchases, isRestore = false)
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _state.update { it.copy(statusMessage = "Purchase cancelled.") }
            }
            else -> {
                _state.update { it.copy(statusMessage = "Purchase did not complete (code ${result.responseCode}).") }
            }
        }
    }

    private fun handlePurchaseList(purchases: List<Purchase>, isRestore: Boolean) {
        val unlockPurchase = purchases.firstOrNull { purchase ->
            purchase.productsList.any { it.productId == FreeTierPolicy.UNLOCK_PRODUCT_ID } ||
                FreeTierPolicy.UNLOCK_PRODUCT_ID in purchase.products
        }
        if (unlockPurchase == null) {
            // If restore ran online and returned no active purchase, handle refunded/revoked state.
            if (isRestore) {
                scope.launch { preferencesRepository.setUnlockedOffline(false) }
                _state.update {
                    it.copy(
                        isUnlocked = false,
                        purchasePending = false,
                        statusMessage = "No active unlock purchase found for this Google account.",
                    )
                }
            }
            return
        }

        when (unlockPurchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                if (!unlockPurchase.isAcknowledged) {
                    val ackParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(unlockPurchase.purchaseToken)
                        .build()
                    billingClient.acknowledgePurchase(ackParams) { ackResult ->
                        if (ackResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            scope.launch { preferencesRepository.setUnlockedOffline(true) }
                            _state.update {
                                it.copy(
                                    isUnlocked = true,
                                    purchasePending = false,
                                    statusMessage = "Unlocked permanently. Every video is now searchable.",
                                )
                            }
                        }
                    }
                } else {
                    scope.launch { preferencesRepository.setUnlockedOffline(true) }
                    _state.update {
                        it.copy(
                            isUnlocked = true,
                            purchasePending = false,
                            statusMessage = if (isRestore) "Purchase restored." else "Unlocked permanently.",
                        )
                    }
                }
            }
            Purchase.PurchaseState.PENDING -> {
                _state.update {
                    it.copy(
                        purchasePending = true,
                        statusMessage = "Purchase is pending confirmation in Google Play.",
                    )
                }
            }
            else -> Unit
        }
    }
}
