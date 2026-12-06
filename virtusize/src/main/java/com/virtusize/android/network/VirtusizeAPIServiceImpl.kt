package com.virtusize.android.network

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import android.view.WindowManager
import com.virtusize.android.BuildConfig
import com.virtusize.android.R
import com.virtusize.android.SharedPreferencesHelper
import com.virtusize.android.data.local.StoreId
import com.virtusize.android.data.local.VirtusizeErrorType
import com.virtusize.android.data.local.VirtusizeEvent
import com.virtusize.android.data.local.VirtusizeLanguage
import com.virtusize.android.data.local.VirtusizeMessageHandler
import com.virtusize.android.data.local.VirtusizeOrder
import com.virtusize.android.data.local.VirtusizeProduct
import com.virtusize.android.data.local.virtusizeError
import com.virtusize.android.data.parsers.BodyProfileRecommendedSizeJsonParser
import com.virtusize.android.data.parsers.JsonUtils
import com.virtusize.android.data.parsers.ProductCheckDataJsonParser
import com.virtusize.android.data.parsers.ProductMetaDataHintsJsonParser
import com.virtusize.android.data.parsers.ProductTypeJsonParser
import com.virtusize.android.data.parsers.StoreJsonParser
import com.virtusize.android.data.parsers.StoreProductJsonParser
import com.virtusize.android.data.parsers.UserBodyProfileJsonParser
import com.virtusize.android.data.parsers.UserProductJsonParser
import com.virtusize.android.data.parsers.UserSessionInfoJsonParser
import com.virtusize.android.data.remote.BodyProfileRecommendedSize
import com.virtusize.android.data.remote.KidBodyProfile
import com.virtusize.android.data.remote.Product
import com.virtusize.android.data.remote.ProductCheckData
import com.virtusize.android.data.remote.ProductMetaDataHints
import com.virtusize.android.data.remote.ProductType
import com.virtusize.android.data.remote.Store
import com.virtusize.android.data.remote.UserBodyProfile
import com.virtusize.android.data.remote.UserSessionInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * A class that handles API requests to the Virtusize server
 * @param context the application context
 * @param messageHandler pass VirtusizeMessageHandler to listen to any Virtusize-related messages
 */
internal class VirtusizeAPIServiceImpl(
    private val context: Context,
    private val messageHandler: VirtusizeMessageHandler?,
) : VirtusizeAPIService {
    // The helper to store data locally using Shared Preferences
    private var sharedPreferencesHelper: SharedPreferencesHelper =
        SharedPreferencesHelper.getInstance(context)

    // Device screen resolution
    private lateinit var resolution: String

    // The HTTP URL connection that is used to make a single request
    private var httpURLConnection: HttpsURLConnection? = null

    // The dispatcher that determines what thread the corresponding coroutine uses for its execution
    private var coroutineDispatcher: CoroutineDispatcher = Dispatchers.IO

    override fun setHTTPURLConnection(urlConnection: HttpsURLConnection?) {
        this.httpURLConnection = urlConnection
    }

    override fun setCoroutineDispatcher(dispatcher: CoroutineDispatcher) {
        this.coroutineDispatcher = dispatcher
    }

    override suspend fun fetchLatestAoyamaVersion(): VirtusizeApiResponse<String> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.fetchLatestAoyamaVersion()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            ).setResponseFormat(VirtusizeApiResponseFormat.STRING).execute(apiRequest)
        }

    override suspend fun productCheck(product: VirtusizeProduct): VirtusizeApiResponse<ProductCheckData> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.productCheck(product)
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(ProductCheckDataJsonParser())
                .execute<ProductCheckData>(apiRequest)
                .also { response ->
                    val storeId = response.successData?.data?.storeId
                    if (storeId != null) {
                        VirtusizeApi.setStoreId(StoreId(storeId))
                    }
                }
        }

    override suspend fun sendProductImageToBackend(product: VirtusizeProduct): VirtusizeApiResponse<ProductMetaDataHints> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.sendProductImageToBackend(product = product)
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(ProductMetaDataHintsJsonParser())
                .execute(apiRequest)
        }

    override suspend fun sendEvent(
        event: VirtusizeEvent,
        withDataProduct: ProductCheckData?,
    ): VirtusizeApiResponse<Any> =
        withContext(Dispatchers.IO) {
            val defaultDisplay =
                (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
            resolution = "${defaultDisplay.height}x${defaultDisplay.width}"

            val apiRequest =
                VirtusizeApi.sendEventToAPI(
                    virtusizeEvent = event,
                    productCheckData = withDataProduct,
                    deviceOrientation =
                        if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                            context.getString(R.string.landscape)
                        } else {
                            context.getString(R.string.portrait)
                        },
                    screenResolution = resolution,
                    versionName = BuildConfig.VERSION_NANE,
                )
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            ).execute(apiRequest)
        }

    override suspend fun sendOrder(
        region: String?,
        order: VirtusizeOrder,
    ): VirtusizeApiResponse<Any> =
        withContext(Dispatchers.IO) {
            // Sets the region from the store info
            order.setRegion(region)
            val apiRequest = VirtusizeApi.sendOrder(order)
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .execute(apiRequest)
        }

    override suspend fun getStoreInfo(): VirtusizeApiResponse<Store> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.getStoreInfo()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(StoreJsonParser())
                .execute(apiRequest)
        }

    override suspend fun getStoreProduct(productId: Int): VirtusizeApiResponse<Product> =
        withContext(
            Dispatchers.IO,
        ) {
            if (productId == 0) {
                return@withContext VirtusizeApiResponse.Error(
                    VirtusizeErrorType.NullProduct.virtusizeError(),
                )
            }
            val apiRequest = VirtusizeApi.getStoreProductInfo(productId.toString())
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(StoreProductJsonParser())
                .execute(apiRequest)
        }

    override suspend fun getProductTypes(): VirtusizeApiResponse<List<ProductType>> =
        withContext(
            Dispatchers.IO,
        ) {
            val apiRequest = VirtusizeApi.getProductTypes()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(ProductTypeJsonParser())
                .execute(apiRequest)
        }

    override suspend fun getProductTypesLocal(context: Context): VirtusizeApiResponse<List<ProductType>> =
        withContext(Dispatchers.IO) {
            try {
                val jsonText =
                    context.resources.openRawResource(
                        com.virtusize.android.core.R.raw.product_types,
                    )
                        .bufferedReader().use { it.readText() }
                val jsonArray = JSONArray(jsonText)
                val jsonParser = ProductTypeJsonParser()
                val productTypes: MutableList<ProductType> = mutableListOf()
                for (i in 0 until jsonArray.length()) {
                    jsonParser.parse(jsonArray.getJSONObject(i))?.let {
                        productTypes.add(it)
                    }
                }

                VirtusizeApiResponse.Success(productTypes)
            } catch (e: Exception) {
                VirtusizeApiResponse.Error(
                    VirtusizeErrorType.JsonParsingError.virtusizeError(
                        extraMessage = e.localizedMessage,
                    ),
                )
            }
        }

    override suspend fun getUserSessionInfo(): VirtusizeApiResponse<UserSessionInfo> =
        withContext(
            Dispatchers.IO,
        ) {
            val apiRequest = VirtusizeApi.getSessions()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(UserSessionInfoJsonParser())
                .execute(apiRequest)
        }

    override suspend fun deleteUser(): VirtusizeApiResponse<Any> =
        withContext(
            Dispatchers.IO,
        ) {
            val apiRequest = VirtusizeApi.deleteUser()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .execute(apiRequest)
        }

    override suspend fun getUserProducts(): VirtusizeApiResponse<List<Product>> =
        withContext(
            Dispatchers.IO,
        ) {
            val apiRequest = VirtusizeApi.getUserProducts()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(UserProductJsonParser())
                .execute(apiRequest)
        }

    override suspend fun getUserBodyProfile(): VirtusizeApiResponse<UserBodyProfile> =
        withContext(
            Dispatchers.IO,
        ) {
            val apiRequest = VirtusizeApi.getUserBodyProfile()
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(UserBodyProfileJsonParser())
                .execute<UserBodyProfile>(apiRequest)
                .also { response ->
                    Log.d("[Aoyama-mobile]", "User body profile response: $response")
                }
        }

    override suspend fun predictUserBodyProfile(kidBodyProfile: KidBodyProfile): VirtusizeApiResponse<UserBodyProfile> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.predictUserBodyMeasurements(kidBodyProfile)
            Log.d("[Aoyama-mobile]", "Predict body measurements request: ${apiRequest.url} ${JSONObject(apiRequest.params)}")
            val response =
                VirtusizeApiTask(
                    httpURLConnection,
                    sharedPreferencesHelper,
                    messageHandler,
                ).execute<JSONObject>(apiRequest)
            Log.d("[Aoyama-mobile]", "Predict body measurements response: $response")
            when (response) {
                is VirtusizeApiResponse.Success ->
                    VirtusizeApiResponse.Success(
                        kidBodyProfile.applyingPredictedMeasurements(JsonUtils.jsonObjectToMap(response.data)),
                    )
                is VirtusizeApiResponse.Error -> response
            }
        }

    override suspend fun getBodyProfileRecommendedItemSize(
        productTypes: List<ProductType>,
        storeProduct: Product,
        userBodyProfile: UserBodyProfile,
    ): VirtusizeApiResponse<ArrayList<BodyProfileRecommendedSize>?> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.getItemSizeRecommendationRequest(productTypes, storeProduct, userBodyProfile)
            Log.d("[Aoyama-mobile]", "Recommended item size request: ${apiRequest.url} ${JSONObject(apiRequest.params)}")
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(BodyProfileRecommendedSizeJsonParser(storeProduct))
                .execute<ArrayList<BodyProfileRecommendedSize>?>(apiRequest)
                .also { response ->
                    Log.d("[Aoyama-mobile]", "Recommended item size response: $response")
                }
        }

    override suspend fun getBodyProfileRecommendedShoeSize(
        productTypes: List<ProductType>,
        storeProduct: Product,
        userBodyProfile: UserBodyProfile,
    ): VirtusizeApiResponse<BodyProfileRecommendedSize?> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.getShoeSizeRecommendationRequest(productTypes, storeProduct, userBodyProfile)
            Log.d("[Aoyama-mobile]", "Recommended shoe size request: ${apiRequest.url} ${JSONObject(apiRequest.params)}")
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(BodyProfileRecommendedSizeJsonParser(storeProduct))
                .execute<BodyProfileRecommendedSize?>(apiRequest)
                .also { response ->
                    Log.d("[Aoyama-mobile]", "Recommended shoe size response: $response")
                }
        }

    override suspend fun getBodyProfileRecommendedKidSize(
        productTypes: List<ProductType>,
        storeProduct: Product,
        userBodyProfile: UserBodyProfile,
    ): VirtusizeApiResponse<BodyProfileRecommendedSize?> =
        withContext(Dispatchers.IO) {
            val apiRequest = VirtusizeApi.getKidSizeRecommendationRequest(productTypes, storeProduct, userBodyProfile)
            Log.d("[Aoyama-mobile]", "Recommended kid size request: ${apiRequest.url} ${JSONObject(apiRequest.params)}")
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .setJsonParser(BodyProfileRecommendedSizeJsonParser(storeProduct))
                .execute<BodyProfileRecommendedSize?>(apiRequest)
                .also { response ->
                    Log.d("[Aoyama-mobile]", "Recommended kid size response: $response")
                }
        }

    override suspend fun getI18n(language: VirtusizeLanguage?): VirtusizeApiResponse<JSONObject> =
        withContext(Dispatchers.IO) {
            val apiRequest =
                VirtusizeApi.getI18n(
                    language ?: (
                        VirtusizeLanguage.entries
                            .find { it.value == Locale.getDefault().language } ?: VirtusizeLanguage.EN
                    ),
                )
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .execute(apiRequest)
        }

    override suspend fun getStoreSpecificI18n(storeName: String): VirtusizeApiResponse<JSONObject> =
        withContext(Dispatchers.IO) {
            val apiRequest =
                VirtusizeApi.getStoreSpecificI18n(storeName)
            VirtusizeApiTask(
                httpURLConnection,
                sharedPreferencesHelper,
                messageHandler,
            )
                .execute(apiRequest)
        }

    override suspend fun loadImage(urlString: String): Bitmap? =
        withContext(Dispatchers.IO) {
            if (urlString.isBlank()) return@withContext null
            var connection: HttpURLConnection? = null
            try {
                connection =
                    (URL(urlString).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = IMAGE_TIMEOUT_MS
                        readTimeout = IMAGE_TIMEOUT_MS
                        // Cloudinary `f_auto` and retailer CDNs pick a format from Accept.
                        // Ask for formats BitmapFactory can decode. A browser-like agent
                        // matches what iOS's URL loader is allowed to fetch.
                        setRequestProperty("Accept", "image/jpeg,image/png,image/webp,image/*;q=0.8")
                        setRequestProperty(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 " +
                                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
                        )
                    }
                if (connection.responseCode !in 200..299) return@withContext null
                connection.inputStream.use { it.readBytes() }.toBitmap()
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            } finally {
                connection?.disconnect()
            }
        }

    private companion object {
        const val IMAGE_TIMEOUT_MS = 15_000
    }
}
