package io.novemberfork.hippiewidgets

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingFlowParams.ProductDetailsParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import io.novemberfork.hippiewidgets.core.Bought
import io.novemberfork.hippiewidgets.core.FULL_VERSION
import io.novemberfork.hippiewidgets.core.Receipt
import io.novemberfork.hippiewidgets.core.bought

/** Whether the full version is for sale. Off, nothing here runs. */
const val SELLING = false

/**
 * Sells the full version: one payment, through the Play Store app, which does
 * the talking to Google. This app has no internet access, and the manifest
 * keeps the library from bringing any.
 *
 * It asks Google again whenever the app is opened, so a purchase follows its owner
 * to a new phone, and a refund ends it. `changed` is called on the main
 * thread when there's something new to show.
 */
class Shop(context: Context, private val changed: () -> Unit) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var product: ProductDetails? = null
    private var connecting = false

    /** Null until Google has answered; then whether this phone can buy. */
    var open: Boolean? = null
        private set

    /** As Google writes it where they are, like "$4.99". */
    val price: String? get() = offer()?.formattedPrice

    private val client = BillingClient.newBuilder(app)
        .setListener { result, purchases -> if (result.ok) settle(purchases.orEmpty(), all = false) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    /** Asks what it costs, and whether it has been bought. */
    fun ask() {
        if (client.isReady) return query()
        // Asking to connect twice is answered with an error.
        if (connecting) return
        connecting = true
        // It doesn't always answer, and a later try might.
        val slow = Runnable { connecting = false; if (open == null) tell { open = false } }
        main.postDelayed(slow, 10_000)
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                main.post { connecting = false; main.removeCallbacks(slow) }
                if (result.ok) query() else tell { open = false }
            }
            override fun onBillingServiceDisconnected() { main.post { connecting = false } }
        })
    }

    private fun query() {
        val wanted = QueryProductDetailsParams.Product.newBuilder().setProductId(FULL_VERSION).setProductType(ProductType.INAPP).build()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(wanted)).build()) { result, found ->
            tell {
                product = if (result.ok) found.productDetailsList.firstOrNull() else null
                open = product != null
            }
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()) { result, purchases ->
            if (result.ok) settle(purchases, all = true)
        }
    }

    private fun offer() = product?.oneTimePurchaseOfferDetailsList?.firstOrNull()

    /** Opens Google's own screen for paying. False if it couldn't. */
    fun buy(activity: Activity): Boolean {
        val product = product ?: return false
        val item = ProductDetailsParams.newBuilder().setProductDetails(product).apply { offer()?.offerToken?.let { setOfferToken(it) } }.build()
        val opened = client.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build()).ok
        // Most likely the connection went; have it back for the next try.
        if (!opened) ask()
        return opened
    }

    /** `all` says these are all there are, so a missing one was refunded. */
    private fun settle(purchases: List<Purchase>, all: Boolean) {
        val receipts = purchases.flatMap { p -> p.products.map { Receipt(it, p.purchaseState == Purchase.PurchaseState.PURCHASED) } }
        tell { if (all || receipts.isNotEmpty()) keepFullVersion(app, bought(receipts, fullVersion(app))) }
        for (p in purchases) if (p.purchaseState == Purchase.PurchaseState.PURCHASED && !p.isAcknowledged) thank(p.purchaseToken, tries = 4)
    }

    /** Tells Google they have what they paid for. It gives the money back
     *  after three days without this, so it's tried until it works, and again
     *  each time the app or a widget asks. */
    private fun thank(token: String, tries: Int) {
        keepOwedThanks(app, true)
        client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()) { result ->
            if (result.ok) keepOwedThanks(app, false)
            else if (tries > 1) main.postDelayed({ if (!closed) thank(token, tries - 1) }, 5_000L * (5 - tries))
        }
    }

    private var closed = false

    fun close() {
        closed = true
        client.endConnection()
    }

    private fun tell(what: () -> Unit) {
        main.post { what(); changed() }
    }

    companion object {
        private var waiting: Shop? = null

        /** For someone who paid the slow way and only looks at the widget:
         *  asks again while a payment, or our answer to it, is unfinished.
         *  Call it on the main thread. */
        fun followUp(context: Context) {
            if (!SELLING || fullVersion(context) != Bought.WAITING && !owesThanks(context)) return
            val shop = waiting ?: Shop(context) {}.also { waiting = it }
            shop.ask()
        }
    }

    private val BillingResult.ok get() = responseCode == BillingResponseCode.OK
}
