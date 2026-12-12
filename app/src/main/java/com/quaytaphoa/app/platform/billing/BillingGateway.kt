package com.quaytaphoa.app.platform.billing

import kotlinx.coroutines.launch

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Pro Lifetime: one-time non-consumable purchase (domain-v1 section 7).
 * The UI talks to this interface; [PlayBillingGateway] is the real Play
 * implementation and [FakeBillingGateway] backs tests / local debug.
 */
interface BillingGateway {
    val isPro: StateFlow<Boolean>
    val priceText: StateFlow<String?>
    suspend fun refresh()
    suspend fun purchase(activity: Activity): Result<Unit>
    suspend fun restore(): Result<Unit>
}

const val PRO_PRODUCT_ID = "quaytaphoa_pro_lifetime"

class PlayBillingGateway(
    context: Context,
    private val onEntitlementChanged: suspend (Boolean) -> Unit,
) : BillingGateway, PurchasesUpdatedListener {

    private val _isPro = MutableStateFlow(false)
    override val isPro: StateFlow<Boolean> = _isPro
    private val _priceText = MutableStateFlow<String?>(null)
    override val priceText: StateFlow<String?> = _priceText

    private var productDetails: ProductDetails? = null
    private var purchaseContinuation: kotlinx.coroutines.CancellableContinuation<Result<Unit>>? = null

    private val billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(this)
        .enablePendingPurchases()
        .build()

    private suspend fun connect(): Boolean {
        if (billingClient.isReady) return true
        return suspendCancellableCoroutine { cont ->
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                }

                override fun onBillingServiceDisconnected() = Unit
            })
        }
    }

    override suspend fun refresh() {
        if (!connect()) return
        // Product details for price display (price always comes from the store).
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(PRO_PRODUCT_ID).setProductType(BillingClient.ProductType.INAPP).build()))
            .build()
        billingClient.queryProductDetailsAsync(params) { _, detailsList ->
            productDetails = detailsList.firstOrNull()
            _priceText.value = productDetails?.oneTimePurchaseOfferDetails?.formattedPrice
        }
        queryPurchases()
    }

    private suspend fun queryPurchases() {
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        val owned = suspendCancellableCoroutine { cont ->
            billingClient.queryPurchasesAsync(params) { _, purchases ->
                val pro = purchases.any { p ->
                    p.products.contains(PRO_PRODUCT_ID) && p.purchaseState == Purchase.PurchaseState.PURCHASED
                }
                purchases.filter { it.products.contains(PRO_PRODUCT_ID) && it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    .forEach { acknowledgeIfNeeded(it) }
                if (cont.isActive) cont.resume(pro)
            }
        }
        _isPro.value = owned
        onEntitlementChanged(owned)
    }

    private fun acknowledgeIfNeeded(purchase: Purchase) {
        if (!purchase.isAcknowledged) {
            val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
            billingClient.acknowledgePurchase(params) { }
        }
    }

    override suspend fun purchase(activity: Activity): Result<Unit> {
        if (!connect()) return Result.failure(IllegalStateException("Không kết nối được tới Google Play"))
        val details = productDetails ?: run {
            refresh()
            productDetails
        } ?: return Result.failure(IllegalStateException("Chưa tải được thông tin gói Pro từ cửa hàng"))
        return suspendCancellableCoroutine { cont ->
            purchaseContinuation = cont
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(
                    listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details).build()),
                )
                .build()
            val result = billingClient.launchBillingFlow(activity, flowParams)
            if (result.responseCode != BillingClient.BillingResponseCode.OK && cont.isActive) {
                cont.resume(Result.failure(IllegalStateException("Không mở được màn hình thanh toán (mã ${result.responseCode})")))
            }
        }
    }

    override suspend fun restore(): Result<Unit> {
        if (!connect()) return Result.failure(IllegalStateException("Không kết nối được tới Google Play"))
        queryPurchases()
        return Result.success(Unit)
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        val cont = purchaseContinuation
        purchaseContinuation = null
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases?.forEach { acknowledgeIfNeeded(it) }
                _isPro.value = true
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch { onEntitlementChanged(true) }
                cont?.resume(Result.success(Unit))
            }
            BillingClient.BillingResponseCode.USER_CANCELED ->
                cont?.resume(Result.failure(IllegalStateException("Bạn đã hủy thanh toán")))
            else ->
                cont?.resume(Result.failure(IllegalStateException("Thanh toán thất bại (mã ${result.responseCode})")))
        }
    }
}

/** Fake entitlement for tests and local development without Play sandbox. */
class FakeBillingGateway(initialPro: Boolean = false) : BillingGateway {
    private val _isPro = MutableStateFlow(initialPro)
    override val isPro: StateFlow<Boolean> = _isPro
    private val _priceText = MutableStateFlow<String?>("199.000 đ")
    override val priceText: StateFlow<String?> = _priceText

    override suspend fun refresh() = Unit
    override suspend fun purchase(activity: Activity): Result<Unit> {
        _isPro.value = true
        return Result.success(Unit)
    }

    override suspend fun restore(): Result<Unit> = Result.success(Unit)

    fun setPro(value: Boolean) {
        _isPro.value = value
    }
}
