package com.virtusize.android

import android.content.Context
import android.graphics.Bitmap
import com.virtusize.android.data.local.SizeComparisonRecommendedSize
import com.virtusize.android.data.local.SizeRecommendationType
import com.virtusize.android.data.local.VirtusizeError
import com.virtusize.android.data.local.VirtusizeErrorType
import com.virtusize.android.data.local.VirtusizeEvent
import com.virtusize.android.data.local.VirtusizeLanguage
import com.virtusize.android.data.local.VirtusizeMessageHandler
import com.virtusize.android.data.local.VirtusizeOrder
import com.virtusize.android.data.local.VirtusizeParams
import com.virtusize.android.data.local.VirtusizeProduct
import com.virtusize.android.data.local.throwError
import com.virtusize.android.data.local.virtusizeError
import com.virtusize.android.data.parsers.I18nLocalizationJsonParser
import com.virtusize.android.data.parsers.UserAuthDataJsonParser
import com.virtusize.android.data.remote.BodyProfileRecommendedSize
import com.virtusize.android.data.remote.I18nLocalization
import com.virtusize.android.data.remote.KidBodyProfile
import com.virtusize.android.data.remote.Product
import com.virtusize.android.data.remote.ProductCheckData
import com.virtusize.android.data.remote.ProductType
import com.virtusize.android.data.remote.Store
import com.virtusize.android.data.remote.UserBodyProfile
import com.virtusize.android.network.VirtusizeAPIService
import com.virtusize.android.network.VirtusizeApiResponse
import com.virtusize.android.util.VirtusizeUtils
import com.virtusize.android.util.deepMerge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection

// This class is used to handle the logic required to access remote and local data sources
class VirtusizeRepository internal constructor(
    private val context: Context,
    private var messageHandler: VirtusizeMessageHandler,
    private var virtusizeAPIService: VirtusizeAPIService,
    private var presenter: VirtusizePresenter? = null,
) {
    // The helper to store data locally using Shared Preferences
    private var sharedPreferencesHelper: SharedPreferencesHelper =
        SharedPreferencesHelper.getInstance(context)

    // Session cache: stores the last fetched session and the time it was fetched
    private var cachedUserSession: Pair<Long, com.virtusize.android.data.remote.UserSessionInfo>? = null
    private val sessionCacheTtlMs = 30 * 60 * 1000L // 30 minutes

    private var userProducts: List<Product>? = null
    private var userProductRecommendedSize: SizeComparisonRecommendedSize? = null
    private var userBodyRecommendedSize: String? = null
    private var userBodyProfileRecommendedSize: BodyProfileRecommendedSize? = null

    // This variable holds the list of product types from the Virtusize API
    private var productTypes: List<ProductType>? = null

    // A map to cache the product data check data of all the visited products
    private val virtusizeProductCheckResponseMap: MutableMap<ExternalProductId, VirtusizeApiResponse<ProductCheckData>> =
        mutableMapOf()

    // A set to cache the store product information of all the visited products
    private val storeProductSet = mutableSetOf<Product>()

    // The external product ID of the last product for which UserSawProduct was sent
    private var lastUserSawProductExternalId: ExternalProductId? = null

    // This variable holds the i18n localization texts
    internal var i18nLocalization: I18nLocalization? = null

    // / The last visited store product on the Virtusize web view
    private var lastProductOnVirtusizeWebView: Product? = null

    // A cached flag from user-session, to see if there is a need to fetch user-measurements
    private var hasSessionBodyMeasurement: Boolean = false

    // A store info to be able to load store specific i18n texts
    // The Store is persistent for the app and never changes
    private var storeInfo: Store? = null

    // A flag indicating if the store specific i18n texts should be reloaded
    // `true` for the first time and if the i18n texts are ever being successfully loaded
    // `false` if the i18n texts do not exist for the store (API returns 403 status code)
    private var shouldReloadStoreSpecificI18n: Boolean = true

    /**
     * Sets the last visited store product on the Virtusize web view
     * @param externalProductId the external product ID set by a client
     */
    internal fun setLastProductOnVirtusizeWebView(externalProductId: ExternalProductId) {
        lastProductOnVirtusizeWebView = getProductBy(externalProductId)
    }

    /**
     * Get the [Product] data by an external product ID
     * @param externalProductId the external product ID set by a client
     */
    internal fun getProductBy(externalProductId: ExternalProductId): Product? {
        return storeProductSet.firstOrNull { product ->
            product.externalId == externalProductId
        }
    }

    /**
     * Checks if the product is valid
     * @param virtusizeProduct the product info set by a client
     * @return true if the product is valid, false otherwise
     */
    internal suspend fun productCheck(virtusizeProduct: VirtusizeProduct): Boolean =
        coroutineScope {
            val productCheckResponse =
                virtusizeProductCheckResponseMap.getOrPut(virtusizeProduct.externalId) {
                    virtusizeAPIService.productCheck(virtusizeProduct)
                }
            if (!productCheckResponse.isSuccessful) {
                productCheckResponse.failureData?.let { error -> messageHandler.onError(error) }
                return@coroutineScope false
            }

            val productCheck = productCheckResponse.successData!!
            virtusizeProduct.productCheckData = productCheck

            val isNewProduct = virtusizeProduct.externalId != lastUserSawProductExternalId

            val productCheckData = productCheck.data ?: return@coroutineScope false

            // Send API Events as non-blocking (only for new valid products)
            if (isNewProduct && productCheckData.validProduct) {
                lastUserSawProductExternalId = virtusizeProduct.externalId
                launch {
                    sendEvent(virtusizeProduct, VirtusizeEvent.UserSawProduct())
                }
                launch {
                    sendEvent(virtusizeProduct, VirtusizeEvent.UserSawWidgetButton())
                }
            }

            if (productCheckData.validProduct) {
                if (productCheckData.fetchMetaData) {
                    if (virtusizeProduct.imageUrl != null) {
                        // If image URL is valid, send image URL to server
                        val sendProductImageResponse =
                            virtusizeAPIService.sendProductImageToBackend(
                                product = virtusizeProduct,
                            )
                        if (!sendProductImageResponse.isSuccessful) {
                            sendProductImageResponse.failureData?.let {
                                messageHandler.onError(
                                    it,
                                )
                            }
                        }
                    } else {
                        VirtusizeErrorType.ImageUrlNotValid.throwError()
                    }
                }

                withContext(Dispatchers.Main) {
                    presenter?.onValidProductCheck(virtusizeProduct)
                }
                return@coroutineScope true
            } else {
                withContext(Dispatchers.Main) {
                    presenter?.hasInPageError(
                        externalProductId = virtusizeProduct.externalId,
                        error =
                            VirtusizeErrorType.InvalidProduct.virtusizeError(
                                extraMessage = virtusizeProduct.externalId,
                            ),
                    )
                }
                return@coroutineScope false
            }
        }

    /**
     * Sends a Virtusize event with the product data check data to the Virtusize API
     * @param product the [VirtusizeProduct] data wit the product check data
     * @param vsEvent the [VirtusizeEvent]
     */
    private suspend fun sendEvent(
        product: VirtusizeProduct,
        vsEvent: VirtusizeEvent,
    ) {
        val sendEventResponse =
            virtusizeAPIService.sendEvent(
                event = vsEvent,
                withDataProduct = product.productCheckData,
            )
        if (sendEventResponse.isSuccessful) {
            messageHandler.onEvent(product, vsEvent)
        }
    }

    /**
     * Fetches the initial data such as store product info, product type lists and i18 localization
     * @param language the display language set by a client
     * @param product the [VirtusizeProduct] data set by a client
     */
    internal suspend fun fetchInitialData(
        language: VirtusizeLanguage?,
        product: VirtusizeProduct,
    ) = coroutineScope {
        val productId = product.productCheckData!!.data!!.productDataId
        val externalProductId = product.externalId

        // Those API requests are independent and can be run in parallel
        val storeDeferred = async { virtusizeAPIService.getStoreProduct(productId) }
        val productTypesDeferred = async { virtusizeAPIService.getProductTypesLocal(context) }
        val languageDeferred = async { fetchLanguage(language) }

        val storeProductResponse = storeDeferred.await()
        val productTypesResponse = productTypesDeferred.await()
        val i18n = languageDeferred.await()

        if (storeProductResponse.successData == null) {
            withContext(Dispatchers.Main) {
                presenter?.hasInPageError(externalProductId, storeProductResponse.failureData)
            }
            return@coroutineScope
        }

        val storeProduct = storeProductResponse.successData!!
        storeProduct.clientProductImageURL = product.imageUrl
        storeProduct.recommendationProductCheckData = product.productCheckData
        storeProductSet.add(storeProduct)

        if (productTypesResponse.successData == null) {
            withContext(Dispatchers.Main) {
                presenter?.hasInPageError(externalProductId, productTypesResponse.failureData)
            }
            return@coroutineScope
        }

        if (i18n == null) {
            withContext(Dispatchers.Main) {
                presenter?.hasInPageError(externalProductId, null)
            }
            return@coroutineScope
        }

        productTypes = productTypesResponse.successData!!
        i18nLocalization = i18n
    }

    /**
     * Sets the display language for the Virtusize widgets
     * @param language the display language set by a client
     */
    internal suspend fun setVsWidgetLanguage(language: VirtusizeLanguage) =
        coroutineScope {
            val languageDeferred = async { fetchLanguage(language) }
            val i18n = languageDeferred.await() ?: return@coroutineScope
            i18nLocalization = i18n
        }

    /**
     * Updates the user session by calling the session API
     * @param forceUpdate if true, bypasses the cache and always fetches a fresh session
     * @param externalProductId the external product ID set by a client
     */
    internal suspend fun updateUserSession(
        forceUpdate: Boolean = false,
        externalProductId: ExternalProductId? = lastProductOnVirtusizeWebView?.externalId,
    ) {
        val cached = cachedUserSession
        val now = System.currentTimeMillis()
        if (!forceUpdate && cached != null && (now - cached.first) < sessionCacheTtlMs) {
            cached.second.apply {
                sharedPreferencesHelper.storeSessionData(userSessionResponse)
                sharedPreferencesHelper.storeAccessToken(accessToken)
                hasSessionBodyMeasurement = hasBodyMeasurement
            }
            return
        }

        val userSessionInfoResponse = virtusizeAPIService.getUserSessionInfo()
        if (userSessionInfoResponse.isSuccessful) {
            userSessionInfoResponse.successData?.apply {
                cachedUserSession = Pair(System.currentTimeMillis(), this)
                sharedPreferencesHelper.storeSessionData(userSessionResponse)
                sharedPreferencesHelper.storeAccessToken(accessToken)
                if (accessToken.isNotBlank() && authToken.isNotBlank()) {
                    sharedPreferencesHelper.storeAuthToken(authToken)
                }
                hasSessionBodyMeasurement = hasBodyMeasurement
            }
        } else {
            withContext(Dispatchers.Main) {
                presenter?.hasInPageError(externalProductId, userSessionInfoResponse.failureData)
            }
        }
    }

    /**
     * Fetches data for InPage recommendation
     * @param externalProductId the external product ID set by a client
     * @param selectedUserProductId the selected product Id from the web view to decide a specific user product to compare with the store product
     * @param shouldUpdateUserProducts determines whether to update user products from the Virtusize API
     * @param shouldUpdateBodyProfile determines whether to update a user's body profile from the Virtusize API
     */
    internal suspend fun fetchDataForInPageRecommendation(
        externalProductId: ExternalProductId? = null,
        selectedUserProductId: Int? = null,
        shouldUpdateUserProducts: Boolean = true,
        shouldUpdateBodyProfile: Boolean = true,
    ) = coroutineScope {
        var storeProduct = lastProductOnVirtusizeWebView
        externalProductId?.let {
            getProductBy(it)?.let { product ->
                storeProduct = product
            }
        }

        val userProductsDeferred =
            if (shouldUpdateUserProducts) {
                async { virtusizeAPIService.getUserProducts() }
            } else {
                null
            }

        // Kids predict from the kids cache. Adult and shoe reuse the cached
        // `getUserBodyProfile` response when present.
        val isKidProduct = storeProduct?.isKid() == true
        val hasBodyMeasurement =
            if (isKidProduct) {
                KidBodyProfile.cached(sharedPreferencesHelper)?.hasKidPredictInputs == true
            } else {
                hasSessionBodyMeasurement
            }

        val recommendedSizeDeferred =
            if (shouldUpdateBodyProfile && hasBodyMeasurement) {
                async { getUserBodyRecommendedSize(storeProduct, productTypes) }
            } else {
                null
            }

        val userProductsResponse = userProductsDeferred?.await()
        // set `userBodyRecommendedSize` only when update is requested
        if (shouldUpdateBodyProfile) {
            // reset userBodyRecommendedSize if update is requested but hasSessionBodyMeasurement is false
            val bodyProfileResult = recommendedSizeDeferred?.await()
            userBodyProfileRecommendedSize = bodyProfileResult
            userBodyRecommendedSize = bodyProfileResult?.sizeName
        }

        if (userProductsResponse != null) {
            if (userProductsResponse.isSuccessful) {
                userProducts = userProductsResponse.successData
            } else if (userProductsResponse.failureData?.code != HttpURLConnection.HTTP_NOT_FOUND) {
                withContext(Dispatchers.Main) {
                    presenter?.hasInPageError(
                        storeProduct?.externalId,
                        userProductsResponse.failureData,
                    )
                }
                return@coroutineScope
            }
        }

        userProductRecommendedSize =
            VirtusizeUtils.findBestFitProductSize(
                userProducts =
                    if (selectedUserProductId != null) {
                        userProducts?.filter { it.id == selectedUserProductId }
                    } else {
                        userProducts
                    },
                storeProduct = storeProduct,
                productTypes = productTypes,
            )
    }

    /**
     * Updates the user body recommended size when a non-empty recommendation is provided
     * @param recommendedSize the recommended size got from the web view
     */
    internal fun updateUserBodyRecommendedSize(recommendedSize: String?) {
        recommendedSize?.takeIf { it.isNotEmpty() }?.let {
            userBodyRecommendedSize = it
        }
    }

    /**
     * Removes the deleted user product by the product ID from the user product list
     * @param userProductID the user product ID
     */
    internal fun deleteUserProduct(userProductID: Int) {
        userProducts = userProducts?.filter { userProduct -> userProduct.id != userProductID }
    }

    /**
     * Updates the recommendation for InPage based on the recommendation type
     * @param externalProductId the external product ID set by a client
     * @param type the selected recommendation compare view type
     */
    internal suspend fun updateInPageRecommendation(
        externalProductId: ExternalProductId? = null,
        type: SizeRecommendationType? = null,
    ) {
        (externalProductId ?: lastProductOnVirtusizeWebView?.externalId)?.let { productId ->
            withContext(Dispatchers.Main) {
                when (type) {
                    SizeRecommendationType.CompareProduct -> {
                        presenter?.gotSizeRecommendations(
                            externalProductId = productId,
                            userProductRecommendedSize = userProductRecommendedSize,
                            userBodyRecommendedSize = null,
                            userBodyWillFit = null,
                        )
                    }

                    SizeRecommendationType.Body -> {
                        presenter?.gotSizeRecommendations(
                            externalProductId = productId,
                            userProductRecommendedSize = null,
                            userBodyRecommendedSize = userBodyRecommendedSize,
                            userBodyWillFit = userBodyProfileRecommendedSize?.willFit,
                        )
                    }

                    else -> {
                        presenter?.gotSizeRecommendations(
                            externalProductId = productId,
                            userProductRecommendedSize = userProductRecommendedSize,
                            userBodyRecommendedSize = userBodyRecommendedSize,
                            userBodyWillFit = userBodyProfileRecommendedSize?.willFit,
                        )
                    }
                }
            }
        }
    }

    /**
     * Clears the kids inputs, the predicted kids measurements, and the body-profile recommendation.
     * The adult/shoe profile cache is left in place.
     */
    internal fun clearKidBodyData() {
        KidBodyProfile.clearCache(sharedPreferencesHelper)
        UserBodyProfile.clearKidPrediction(sharedPreferencesHelper)
        userBodyRecommendedSize = null
        userBodyProfileRecommendedSize = null
    }

    /**
     * Drops the cached adult/shoe profile and the cached kids prediction.
     * Kids age, weight, gender and height stay.
     */
    internal fun invalidateApiBodyProfileCache() {
        UserBodyProfile.clearCache(sharedPreferencesHelper)
        UserBodyProfile.clearKidPrediction(sharedPreferencesHelper)
    }

    /**
     * Drops everything that was fetched for the previous store: product checks, store products,
     * the user session, user products, recommendations, the store info used for store specific
     * i18n texts, and the cached body profile responses.
     * Called when the API key or the environment changes. Tokens and the kids inputs stay.
     */
    internal fun clearStoreData() {
        virtusizeProductCheckResponseMap.clear()
        storeProductSet.clear()
        lastUserSawProductExternalId = null
        lastProductOnVirtusizeWebView = null

        cachedUserSession = null
        hasSessionBodyMeasurement = false
        userProducts = null
        userProductRecommendedSize = null
        userBodyRecommendedSize = null
        userBodyProfileRecommendedSize = null
        invalidateApiBodyProfileCache()

        storeInfo = null
        shouldReloadStoreSpecificI18n = true
    }

    /**
     * Clear user session and the data related to size recommendations
     */
    internal suspend fun clearUserData() {
        cachedUserSession = null
        virtusizeAPIService.deleteUser()
        sharedPreferencesHelper.storeAuthToken("")
        clearKidBodyData()
        UserBodyProfile.clearCache(sharedPreferencesHelper)

        userProducts = null
        userProductRecommendedSize = null
        userBodyRecommendedSize = null
        userBodyProfileRecommendedSize = null
    }

    /**
     * Gets size recommendation for a store product that would best fit a user's body.
     * @param storeProduct the store product
     * @param productTypes a list of product types
     * @return [BodyProfileRecommendedSize] containing the size name and willFit flag, or null if not available
     */
    private suspend fun getUserBodyRecommendedSize(
        storeProduct: Product?,
        productTypes: List<ProductType>?,
    ): BodyProfileRecommendedSize? {
        if (storeProduct == null || productTypes == null || storeProduct.isAccessory()) {
            return null
        }
        val userBodyProfileResponse =
            if (storeProduct.isKid()) {
                fetchKidsBodyProfile()
            } else {
                fetchUserBodyProfile()
            }
        if (userBodyProfileResponse.successData != null) {
            if (storeProduct.isShoe()) {
                val bodyProfileRecommendedSizeResponse =
                    virtusizeAPIService.getBodyProfileRecommendedShoeSize(
                        productTypes,
                        storeProduct,
                        userBodyProfileResponse.successData!!,
                    )
                return bodyProfileRecommendedSizeResponse.successData
            } else if (storeProduct.isKid()) {
                val bodyProfileRecommendedSizeResponse =
                    virtusizeAPIService.getBodyProfileRecommendedKidSize(
                        productTypes,
                        storeProduct,
                        userBodyProfileResponse.successData!!,
                    )
                return bodyProfileRecommendedSizeResponse.successData
            } else {
                val bodyProfileRecommendedSizeResponse =
                    virtusizeAPIService.getBodyProfileRecommendedItemSize(
                        productTypes,
                        storeProduct,
                        userBodyProfileResponse.successData!!,
                    )
                return bodyProfileRecommendedSizeResponse.successData?.get(0)
            }
        } else if (userBodyProfileResponse.failureData?.code != HttpURLConnection.HTTP_NOT_FOUND) {
            userBodyProfileResponse.failureData?.let {
                messageHandler.onError(it)
            }
        }
        return null
    }

    /**
     * Adult and shoe: return the cached `getUserBodyProfile` response, or fetch and store it.
     */
    private suspend fun fetchUserBodyProfile(): VirtusizeApiResponse<UserBodyProfile> {
        UserBodyProfile.cached(sharedPreferencesHelper)?.let { return VirtusizeApiResponse.Success(it) }
        val result = virtusizeAPIService.getUserBodyProfile()
        result.successData?.let { UserBodyProfile.cache(sharedPreferencesHelper, it) }
        return result
    }

    /**
     * Kids: return the cached predicted measurements, or predict from the widget inputs and store them.
     */
    private suspend fun fetchKidsBodyProfile(): VirtusizeApiResponse<UserBodyProfile> {
        UserBodyProfile.cachedKidPrediction(sharedPreferencesHelper)?.let { return VirtusizeApiResponse.Success(it) }
        val inputs = KidBodyProfile.cached(sharedPreferencesHelper)
        if (inputs == null || !inputs.hasKidPredictInputs) {
            return VirtusizeApiResponse.Error(VirtusizeErrorType.WardrobeNotFound.virtusizeError())
        }
        val result = virtusizeAPIService.predictUserBodyProfile(inputs)
        result.successData?.let { UserBodyProfile.cacheKidPrediction(sharedPreferencesHelper, it) }
        return result
    }

    /**
     * Sends an order to the Virtusize server
     * @param params [VirtusizeParams]
     * @param order [VirtusizeOrder]
     * @param onSuccess the optional success callback to notify sending an order is successful
     * @param onError the optional error callback to get the [VirtusizeError]
     */
    internal suspend fun sendOrder(
        params: VirtusizeParams,
        order: VirtusizeOrder,
        onSuccess: ((Any?) -> Unit)?,
        onError: ((VirtusizeError) -> Unit)?,
    ) {
        // Throws the error if the user id is not set up or empty
        if (params.externalUserId.isNullOrEmpty()) {
            VirtusizeErrorType.UserIdNullOrEmpty.throwError()
        }
        val storeInfoResponse = virtusizeAPIService.getStoreInfo()
        if (storeInfoResponse.isSuccessful) {
            val sendOrderResponse =
                virtusizeAPIService.sendOrder(storeInfoResponse.successData?.region, order)
            if (sendOrderResponse.isSuccessful) {
                onSuccess?.invoke(sendOrderResponse.successData)
            } else {
                sendOrderResponse.failureData?.let { onError?.invoke(it) }
            }
        } else {
            storeInfoResponse.failureData?.let { onError?.invoke(it) }
        }
    }

    /**
     * Loads an image URL and returns the bitmap of the image
     * @param urlString the image URL string
     * @return the bitmap of the image
     */
    internal suspend fun loadImage(urlString: String?): Bitmap? = if (urlString == null) null else virtusizeAPIService.loadImage(urlString)

    /**
     * Updates the browser ID and the auth token from the data of the event user-auth-data
     * @param eventJsonObject the event data in JSONObject
     */
    internal fun updateUserAuthData(eventJsonObject: JSONObject) {
        try {
            val userAutoData = UserAuthDataJsonParser().parse(eventJsonObject)
            sharedPreferencesHelper.storeBrowserId(userAutoData?.bid)
            sharedPreferencesHelper.storeAuthToken(userAutoData?.auth)
        } catch (e: JSONException) {
            messageHandler.onError(
                VirtusizeErrorType.JsonParsingError.virtusizeError(
                    extraMessage = e.localizedMessage,
                ),
            )
        }
    }

    /**
     * Caches kids widget inputs (`user-selected-gender` and `user-updated-body-measurements`
     * whose `source` is `kids`) on [KidBodyProfile].
     * Every value present overrides the cached one; absent values are kept.
     * @param eventJsonObject the event data in JSONObject
     * @return true if the event came from the kids flow
     */
    internal fun updateKidBodyData(eventJsonObject: JSONObject): Boolean {
        if (!KidBodyProfile.isKidsEvent(eventJsonObject)) {
            return false
        }
        KidBodyProfile.cacheKidsEvent(sharedPreferencesHelper, eventJsonObject)
        return true
    }

    internal suspend fun fetchLanguage(language: VirtusizeLanguage?): I18nLocalization? =
        coroutineScope {
            // load common and specific localizations concurrently
            val languageDeferred = async { virtusizeAPIService.getI18n(language) }
            val storeLangDeferred =
                async {
                    // fetch Store to be able to load specific i18n by store name
                    if (storeInfo == null) {
                        val storeResponse = virtusizeAPIService.getStoreInfo()
                        storeInfo = storeResponse.successData
                    }

                    // skip loading if specific i18n does not exist for current store
                    if (!shouldReloadStoreSpecificI18n) {
                        return@async null
                    }

                    // load specific i18n
                    storeInfo?.let {
                        virtusizeAPIService.getStoreSpecificI18n(it.shortName)
                    }
                }

            // await for both loadings
            val i18nResponse = languageDeferred.await()
            val storeI18nResponse = storeLangDeferred.await()

            // prepare common i18n and i18n JSON parser
            val i18nJson = i18nResponse.successData ?: return@coroutineScope null
            val i18nParser = I18nLocalizationJsonParser(context, language)

            // if the i18n texts does not exist for specific store - never load it again
            if (storeI18nResponse?.failureData?.code == 403) {
                shouldReloadStoreSpecificI18n = false
                // i18n for the store does not exists, move on with default i18n
                return@coroutineScope i18nParser.parse(i18nJson)
            }

            // merge `storeI18n` over `i18n`
            val storeI18n = storeI18nResponse?.successData?.getJSONObject("mobile")
            storeI18n?.let {
                val lang = language?.value ?: "en"
                if (storeI18n.has(lang)) {
                    i18nJson.getJSONObject("keys").deepMerge(it.getJSONObject(lang))
                }
            }
            return@coroutineScope i18nParser.parse(i18nJson)
        }
}

private typealias ExternalProductId = String
