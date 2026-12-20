package com.cloudgallery.app.data.repository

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
import com.cloudgallery.app.data.local.prefs.UserPreferencesRepository
import com.cloudgallery.app.security.DiagnosticLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProBillingUiState(
    val isPlayBillingAvailable: Boolean = false,
    val formattedPrice: String? = null,
    val statusMessage: String = "Google Play Billing initializes when installed from Google Play."
)

class BillingRepository(
    context: Context,
    private val prefsRepo: UserPreferencesRepository,
    private val logger: DiagnosticLogger
) : PurchasesUpdatedListener {

    companion object {
        const val PRO_SKU_ID = "cloud_gallery_pro_lifetime"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ProBillingUiState())
    val state: StateFlow<ProBillingUiState> = _state.asStateFlow()

    private var productDetails: ProductDetails? = null

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .build()

    fun connectAndQuery() {
        if (billingClient.isReady) {
            queryProProduct()
            queryExistingPurchases()
            return
        }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProProduct()
                    queryExistingPurchases()
                } else {
                    _state.value = ProBillingUiState(
                        isPlayBillingAvailable = false,
                        statusMessage = "Play Billing unavailable in this build (${result.debugMessage.ifBlank { "code ${result.responseCode}" }})."
                    )
                }
            }

            override fun onBillingServiceDisconnected() {
                _state.value = _state.value.copy(isPlayBillingAvailable = false)
            }
        })
    }

    private fun queryProProduct() {
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(
                listOf(
                    QueryProductDetailsParams.Product.newBuilder()
                        .setProductId(PRO_SKU_ID)
                        .setProductType(BillingClient.ProductType.INAPP)
                        .build()
                )
            )
            .build()
        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            val details = detailsList.firstOrNull()
            if (result.responseCode == BillingClient.BillingResponseCode.OK && details != null) {
                productDetails = details
                _state.value = ProBillingUiState(
                    isPlayBillingAvailable = true,
                    formattedPrice = details.oneTimePurchaseOfferDetails?.formattedPrice,
                    statusMessage = "One-time purchase available via Google Play."
                )
            } else {
                _state.value = ProBillingUiState(
                    isPlayBillingAvailable = false,
                    formattedPrice = null,
                    statusMessage = "Pro product ($PRO_SKU_ID) is not configured in Play Console for this build."
                )
            }
        }
    }

    private fun queryExistingPurchases() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(purchases)
            }
        }
    }

    fun launchPurchaseFlow(activity: Activity): Boolean {
        val details = productDetails ?: return false
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(
                listOf(
                    BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(details)
                        .build()
                )
            )
            .build()
        val res = billingClient.launchBillingFlow(activity, flowParams)
        return res.responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            handlePurchases(purchases)
        } else if (result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            logger.w("BillingRepository", "Purchase flow ended with code=${result.responseCode}")
        }
    }

    private fun handlePurchases(purchases: List<Purchase>) {
        scope.launch {
            val proPurchase = purchases.firstOrNull {
                PRO_SKU_ID in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED
            }
            if (proPurchase != null) {
                if (!proPurchase.isAcknowledged) {
                    val ackParams = AcknowledgePurchaseParams.newBuilder()
                        .setPurchaseToken(proPurchase.purchaseToken)
                        .build()
                    billingClient.acknowledgePurchase(ackParams) { }
                }
                prefsRepo.setProUnlocked(true)
            }
        }
    }
}
