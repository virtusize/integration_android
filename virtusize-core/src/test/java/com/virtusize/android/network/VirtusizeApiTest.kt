package com.virtusize.android.network

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.virtusize.android.core.BuildConfig
import com.virtusize.android.data.local.VirtusizeEnvironment
import com.virtusize.android.data.local.VirtusizeEvent
import com.virtusize.android.data.local.VirtusizeLanguage
import com.virtusize.android.data.local.VirtusizeOrder
import com.virtusize.android.data.local.VirtusizeOrderItem
import com.virtusize.android.data.parsers.JsonUtils
import com.virtusize.android.data.parsers.ProductCheckDataJsonParser
import com.virtusize.android.data.remote.Measurement
import com.virtusize.android.data.remote.ProductSize
import com.virtusize.android.fixtures.ProductFixtures
import com.virtusize.android.fixtures.TestFixtures
import com.virtusize.android.network.VirtusizeApi.DEFAULT_AOYAMA_VERSION
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
internal class VirtusizeApiTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val defaultDisplay = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
    private val resolution = "${defaultDisplay.height}x${defaultDisplay.width}"
    private val versionCode = BuildConfig.VERSION_NANE

    @Before
    fun initVirtusizeApi() {
        VirtusizeApi.init(
            env = VirtusizeEnvironment.STAGING,
            key = TestFixtures.API_KEY,
            userId = TestFixtures.USER_ID,
            branch = null,
        )
    }

    @Test
    fun `test productCheck should return expected API request`() {
        val actualApiRequest = VirtusizeApi.productCheck(TestFixtures.VIRTUSIZE_PRODUCT)

        val expectedUrl =
            "https://services.virtusize.com/stg/product/check" +
                "?apiKey=${TestFixtures.API_KEY}" +
                "&externalId=${TestFixtures.EXTERNAL_ID}" +
                "&version=1"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test fetchLatestAoyamaVersion in staging should return expected url`() {
        val actualApiRequest = VirtusizeApi.fetchLatestAoyamaVersion()

        val expectedUrl = "https://static.api.virtusize.com/a/aoyama/latest.txt"

        assertThat(actualApiRequest.url).isEqualTo(expectedUrl)
    }

    @Test
    fun `test getVirtusizeWebView in staging should return expected url`() {
        val actualUrl = VirtusizeApi.getVirtusizeWebViewURL(DEFAULT_AOYAMA_VERSION)

        val expectedUrl = "https://static.api.virtusize.com/a/aoyama/$DEFAULT_AOYAMA_VERSION/sdk-webview.html"

        assertThat(actualUrl).isEqualTo(expectedUrl)
    }

    @Test
    fun `test getVirtusizeWebView in japan env should return expected url`() {
        VirtusizeApi.init(
            VirtusizeEnvironment.JAPAN,
            TestFixtures.API_KEY,
            TestFixtures.USER_ID,
            null,
        )
        val actualUrl = VirtusizeApi.getVirtusizeWebViewURL(DEFAULT_AOYAMA_VERSION)
        val expectedUrl = "https://static.api.virtusize.jp/a/aoyama/$DEFAULT_AOYAMA_VERSION/sdk-webview.html"

        assertThat(actualUrl).isEqualTo(expectedUrl)
    }

    @Test
    fun `test getVirtusizeWebViewURLForSpecificClients in default global env should return expected url`() {
        val actualUrl = VirtusizeApi.getVirtusizeWebViewURLForSpecificClients()
        val expectedUrl = "https://static.api.virtusize.com/a/aoyama/testing/privacy-policy-phase2-vue/sdk-webview.html"
        assertThat(actualUrl).isEqualTo(expectedUrl)
    }

    @Test
    fun `test sendProductImageToBackend should return expected API request`() {
        val actualApiRequest =
            VirtusizeApi.sendProductImageToBackend(TestFixtures.VIRTUSIZE_PRODUCT)

        val expectedUrl = "https://staging.virtusize.com/rest-api/v1/product-meta-data-hints"

        val expectedParams = mutableMapOf<String, Any>()
        TestFixtures.VIRTUSIZE_PRODUCT.productCheckData?.data?.storeId?.let {
            expectedParams["store_id"] = it.toString()
        }
        expectedParams["external_id"] = TestFixtures.VIRTUSIZE_PRODUCT.externalId
        expectedParams["image_url"] = TestFixtures.VIRTUSIZE_PRODUCT.imageUrl!!
        expectedParams["api_key"] = TestFixtures.API_KEY

        assertThat(actualApiRequest.url).isEqualTo(expectedUrl)
        assertThat(actualApiRequest.method).isEquivalentAccordingToCompareTo(HttpMethod.POST)
        assertThat(actualApiRequest.params).containsExactlyEntriesIn(expectedParams)
    }

    @Test
    fun `test sendEventToAPI should return expected API request`() {
        val event = VirtusizeEvent.UserSawProduct()
        val actualApiRequest =
            VirtusizeApi.sendEventToAPI(
                event,
                TestFixtures.PRODUCT_CHECK,
                TestFixtures.ORIENTATION,
                resolution,
                versionCode,
            )

        val expectedParams =
            mutableMapOf<String, Any>(
                "name" to event.name,
                "apiKey" to TestFixtures.API_KEY,
                "type" to "user",
                "source" to "integration-android",
                "userCohort" to "direct",
                "widgetType" to "mobile",
                "browserOrientation" to TestFixtures.ORIENTATION,
                "browserResolution" to resolution,
                "integrationVersion" to versionCode.toString(),
                "snippetVersion" to versionCode.toString(),
            )

        val productCheck = TestFixtures.PRODUCT_CHECK
        expectedParams["storeProductExternalId"] = productCheck.productId

        productCheck.data?.let { data ->
            expectedParams["storeId"] = data.storeId.toString()
            expectedParams["storeName"] = data.storeName
            expectedParams["storeProductType"] = data.productTypeName
        }

        event.data?.optJSONObject("data")?.let {
            expectedParams.plus(JsonUtils.jsonObjectToMap(it))
        }

        assertThat(actualApiRequest.url).isEqualTo("https://events.staging.virtusize.com")
        assertThat(actualApiRequest.method).isEquivalentAccordingToCompareTo(HttpMethod.POST)
        assertThat(actualApiRequest.params).containsExactlyEntriesIn(expectedParams)
    }

    @Test
    fun `test sendOrder should return expected API request`() {
        val order = VirtusizeOrder("888400111032")
        order.items =
            mutableListOf(
                VirtusizeOrderItem(
                    "P001",
                    "L",
                    "Large",
                    "P001_SIZEL_RED",
                    "http://images.example.com/products/P001/red/image1xl.jpg",
                    "Red",
                    "W",
                    5100.00,
                    "JPY",
                    1,
                    "http://example.com/products/P001",
                ),
            )
        val actualApiRequest = VirtusizeApi.sendOrder(order)

        val expectedParams =
            mutableMapOf(
                "apiKey" to TestFixtures.API_KEY,
                "externalOrderId" to "888400111032",
                "externalUserId" to TestFixtures.USER_ID,
                "items" to
                    mutableListOf<MutableMap<String, Any>>(
                        mutableMapOf(
                            "externalProductId" to "P001",
                            "size" to "L",
                            "sizeAlias" to "Large",
                            "variantId" to "P001_SIZEL_RED",
                            "imageUrl" to "http://images.example.com/products/P001/red/image1xl.jpg",
                            "color" to "Red",
                            "gender" to "W",
                            "unitPrice" to 5100.00,
                            "currency" to "JPY",
                            "quantity" to 1,
                            "url" to "http://example.com/products/P001",
                        ),
                    ),
            )

        assertThat(actualApiRequest.url).isEqualTo("https://staging.virtusize.com/a/api/v3/orders")
        assertThat(actualApiRequest.method).isEquivalentAccordingToCompareTo(HttpMethod.POST)
        assertThat(actualApiRequest.params).containsExactlyEntriesIn(expectedParams)
    }

    @Test
    fun `test getStoreInfo should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getStoreInfo()

        val expectedUrl =
            "https://staging.virtusize.com/a/api/v3/stores/api-key/test_apiKey" +
                "?format=json"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test getStoreProductInfo should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getStoreProductInfo("16099122")

        val expectedUrl =
            "https://services.virtusize.com/stg/a/api/v3/store-products/16099122" +
                "?format=json"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test getProductTypes should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getProductTypes()

        val expectedUrl = "https://services.virtusize.com/stg/a/api/v3/product-types"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test getI18n should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getI18n(VirtusizeLanguage.KR)

        val expectedUrl = "https://i18n.virtusize.jp/bundle-payloads/aoyama/ko"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test getOrders should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getSessions()

        val expectedUrl = "https://staging.virtusize.com/a/api/v3/sessions"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.POST)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test getUserProducts should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getUserProducts()

        val expectedUrl = "https://staging.virtusize.com/a/api/v3/user-products"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET, mutableMapOf(), true)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test getUserBodyProfile should return expected API request`() {
        val actualApiRequest = VirtusizeApi.getUserBodyProfile()

        val expectedUrl = "https://staging.virtusize.com/a/api/v3/user-body-measurements/"

        val expectedApiRequest = ApiRequest(expectedUrl, HttpMethod.GET, mutableMapOf(), true)

        assertThat(actualApiRequest).isEqualTo(expectedApiRequest)
    }

    @Test
    fun `test predictUserBodyMeasurements should return expected API request`() {
        val actualApiRequest = VirtusizeApi.predictUserBodyMeasurements(TestFixtures.kidsPredictInputs)

        val expectedUrl = "https://staging.virtusize.com/a/api/v3/user-body-measurements-predict"
        val expectedParams = mapOf("gender" to "boy", "height" to 1070, "weight" to 17, "age" to 5)
        assertThat(actualApiRequest).isEqualTo(ApiRequest(expectedUrl, HttpMethod.POST, expectedParams, true))
        assertThat(JSONObject(actualApiRequest.params).toString())
            .isEqualTo("""{"gender":"boy","height":1070,"weight":17,"age":5}""")
    }

    @Test
    fun `test getKidSizeRecommendationRequest should return expected API request`() {
        val actualApiRequest =
            VirtusizeApi.getKidSizeRecommendationRequest(
                ProductFixtures.productTypes(),
                ProductFixtures.storeProduct(gender = "kids"),
                TestFixtures.userBodyProfile,
            )

        assertThat(actualApiRequest.url).isEqualTo("https://size-recommendation.staging.virtusize.jp/kid")
        assertThat(actualApiRequest.method).isEqualTo(HttpMethod.POST)
        // Same headers as the web widget: `Authorization: Token`
        assertThat(actualApiRequest.authorization).isTrue()
        assertThat(actualApiRequest.params["ext_product_id"]).isEqualTo("694")

        // Android's JSONObject keeps the insertion order the /kid API depends on
        // (this test runs on Robolectric, i.e. against the Android implementation)
        val json = JSONObject(actualApiRequest.params).toString()
        val expectedProductPrefix =
            """{"product":{"brand":"Virtusize","gender":"kids","productType":"jacket",""" +
                """"sizeNames":["36","38"],"size_measurements":{"36":"""
        assertThat(json).startsWith(expectedProductPrefix)
        assertThat(json.indexOf("\"36\":")).isLessThan(json.indexOf("\"38\":"))
        assertThat(json).endsWith(""""ext_product_id":"694"}""")
    }

    @Test
    fun `kid payload prefers product check fields without reordering the catalog chart`() {
        val product = ProductFixtures.storeProduct(gender = "kids")
        product.recommendationProductCheckData =
            ProductCheckDataJsonParser().parse(
                JSONObject(
                    """
                    {"data":{"brand":"PDC Brand","gender":"girl","productTypeName":"longSleeve",
                    "sizeNames":{"L":"Large","120":"120 cm","J/XS":"XS","90":"90 cm"}}}
                    """.trimIndent(),
                ),
            )
        val request =
            VirtusizeApi.getKidSizeRecommendationRequest(ProductFixtures.productTypes(), product, TestFixtures.userBodyProfile)
        val payload = JSONObject(JSONObject(request.params).toString())
        val kidProduct = payload.getJSONObject("product")
        assertThat(kidProduct.getString("brand")).isEqualTo("PDC Brand")
        assertThat(kidProduct.getString("gender")).isEqualTo("girl")
        assertThat(kidProduct.getString("productType")).isEqualTo("longSleeve")
        val sizeNames = kidProduct.getJSONArray("sizeNames")
        assertThat(List(sizeNames.length(), sizeNames::getString)).containsExactly("90", "120", "L", "J/XS").inOrder()
        assertThat(kidProduct.getJSONObject("size_measurements").keys().asSequence().toList())
            .containsExactly("36", "38")
            .inOrder()
        assertThat(payload.getString("ext_product_id")).isEqualTo("694")
    }

    @Test
    fun `shoe payload uses jp without changing the environment route`() {
        VirtusizeApi.init(
            env = VirtusizeEnvironment.KOREA,
            key = TestFixtures.API_KEY,
            userId = TestFixtures.USER_ID,
            branch = null,
        )
        val request =
            VirtusizeApi.getShoeSizeRecommendationRequest(
                ProductFixtures.productTypes(),
                ProductFixtures.storeProduct(),
                TestFixtures.userBodyProfile,
            )
        assertThat(request.url).isEqualTo("https://size-recommendation.virtusize.kr/shoe")
        assertThat(request.method).isEqualTo(HttpMethod.POST)
        assertThat(request.authorization).isFalse()
        val payload = JSONObject(JSONObject(request.params).toString())
        assertThat(payload.getString("region")).isEqualTo("jp")
        assertThat(payload.getString("product_name")).isEmpty()
        assertThat(payload.getJSONObject("body_data").length()).isEqualTo(27)
        assertThat(payload.getJSONObject("additional_info").get("item_measurements")).isEqualTo(JSONObject.NULL)
    }

    @Test
    fun `recommendation metadata recursively snake cases JSON properties without renaming chart labels`() {
        val chartLabel = "JP/XS"
        val sizes = listOf(ProductSize(chartLabel, setOf(Measurement("frontRise", 245))))
        val product = ProductFixtures.storeProduct(sizeList = sizes)
        val meta = product.storeProductMeta!!
        product.storeProductMeta =
            meta.copy(
                additionalInfo =
                    meta.additionalInfo!!.copy(
                        modelInfo = mapOf("height" to 175, "size" to chartLabel, "extraData" to listOf(mapOf("chestWidth" to 42))),
                        sizetable =
                            JSONObject(
                                """{"sizeRows":[{"sizeLabel":"JP/XS","isEnabled":false,"fixedValue":2.5,"explicitNull":null}]}""",
                            ),
                        fitAdjust = JSONArray("""[[{"adjustBy":1.5}],"keepCamelCase",null]"""),
                        noVisor = mapOf("silhouetteData" to mapOf("isDisabled" to true)),
                        sizingRegion = JSONObject("""{"defaultRegion":"JP"}"""),
                        clientSizeOrder = JSONArray("""["JP/XS"]"""),
                        category = "",
                        widthType = "",
                        frontShape = "",
                    ),
            )
        val productTypes = ProductFixtures.productTypes()
        val profile = TestFixtures.userBodyProfile
        val itemRequest = VirtusizeApi.getItemSizeRecommendationRequest(productTypes, product, profile)
        val item = JSONObject(JSONObject(itemRequest.params).toString()).getJSONArray("items").getJSONObject(0)
        val itemInfo = item.getJSONObject("additional_info")
        val row = itemInfo.getJSONObject("sizetable").getJSONArray("size_rows").getJSONObject(0)
        assertThat(row.get("size_label")).isEqualTo(chartLabel)
        assertThat(row.get("is_enabled")).isEqualTo(false)
        assertThat(row.get("fixed_value")).isEqualTo(2.5)
        assertThat(row.get("explicit_null")).isEqualTo(JSONObject.NULL)
        assertThat(row.has("sizeLabel")).isFalse()
        assertThat(itemInfo.getJSONObject("no_visor").getJSONObject("silhouette_data").get("is_disabled")).isEqualTo(true)
        assertThat(itemInfo.getJSONArray("client_size_order").get(0)).isEqualTo(chartLabel)
        val fit = item.getJSONArray("fit_adjust")
        assertThat(fit.getJSONArray(0).getJSONObject(0).get("adjust_by")).isEqualTo(1.5)
        assertThat(fit.get(1)).isEqualTo("keepCamelCase")
        assertThat(fit.get(2)).isEqualTo(JSONObject.NULL)

        val shoeRequest = VirtusizeApi.getShoeSizeRecommendationRequest(productTypes, product, profile)
        val shoe = JSONObject(JSONObject(shoeRequest.params).toString())
        val shoeInfo = shoe.getJSONObject("additional_info")
        for ((request, info) in listOf(item to itemInfo, shoe to shoeInfo)) {
            assertThat(info.getJSONObject("model_info").getJSONArray("extra_data").getJSONObject(0).get("chest_width"))
                .isEqualTo(42)
            assertThat(info.getJSONObject("sizing_region").get("default_region")).isEqualTo("JP")
            for (chart in listOf(info.getJSONObject("sizes"), request.getJSONObject("item_sizes_orig"))) {
                assertThat(chart.keys().asSequence().toList()).containsExactly(chartLabel)
                assertThat(chart.getJSONObject(chartLabel).get("front_rise")).isEqualTo(245)
            }
        }
        for (field in listOf("category", "width_type", "front_shape")) {
            assertThat(shoeInfo.get(field)).isEqualTo("")
        }
    }

    @Test
    fun `test getItemSizeRecommendationRequest should return expected API request`() {
        val actualApiRequest =
            VirtusizeApi.getItemSizeRecommendationRequest(
                ProductFixtures.productTypes(),
                ProductFixtures.storeProduct(),
                TestFixtures.userBodyProfile,
            )

        val expectedUrl = "https://size-recommendation.staging.virtusize.jp/item"

        assertThat(actualApiRequest.url).isEqualTo(expectedUrl)
        assertThat(actualApiRequest.method).isEqualTo(HttpMethod.POST)
        assertThat(actualApiRequest.authorization).isEqualTo(false)
        assertThat(actualApiRequest.params["user_gender"]).isEqualTo("female")
        assertThat(actualApiRequest.params["user_height"]).isEqualTo(1630)
        assertThat(actualApiRequest.params["user_weight"]).isEqualTo(50)
        assertThat(actualApiRequest.params["body_data"]).isEqualTo(
            mutableMapOf(
                "waist_width" to
                    mutableMapOf(
                        "value" to 225,
                        "predicted" to true,
                    ),
                "chest" to
                    mutableMapOf(
                        "value" to 760,
                        "predicted" to true,
                    ),
                "bust_width" to
                    mutableMapOf(
                        "value" to 245,
                        "predicted" to true,
                    ),
                "thigh" to
                    mutableMapOf(
                        "value" to 480,
                        "predicted" to true,
                    ),
                "shoulder_width" to
                    mutableMapOf(
                        "value" to 340,
                        "predicted" to true,
                    ),
                "hip_height" to
                    mutableMapOf(
                        "value" to 750,
                        "predicted" to true,
                    ),
                "knee_height" to
                    mutableMapOf(
                        "value" to 395,
                        "predicted" to true,
                    ),
                "neck" to
                    mutableMapOf(
                        "value" to 300,
                        "predicted" to true,
                    ),
                "waist_height" to
                    mutableMapOf(
                        "value" to 920,
                        "predicted" to true,
                    ),
                "hip" to
                    mutableMapOf(
                        "value" to 830,
                        "predicted" to true,
                    ),
                "armpit_height" to
                    mutableMapOf(
                        "value" to 1130,
                        "predicted" to true,
                    ),
                "bicep" to
                    mutableMapOf(
                        "value" to 220,
                        "predicted" to true,
                    ),
                "inseam" to
                    mutableMapOf(
                        "value" to 700,
                        "predicted" to true,
                    ),
                "head_height" to
                    mutableMapOf(
                        "value" to 215,
                        "predicted" to true,
                    ),
                "hip_width" to
                    mutableMapOf(
                        "value" to 300,
                        "predicted" to true,
                    ),
                "sleeve" to
                    mutableMapOf(
                        "value" to 720,
                        "predicted" to true,
                    ),
                "bust" to
                    mutableMapOf(
                        "value" to 755,
                        "predicted" to true,
                    ),
                "waist" to
                    mutableMapOf(
                        "value" to 630,
                        "predicted" to true,
                    ),
                "sleeve_length" to
                    mutableMapOf(
                        "value" to 520,
                        "predicted" to true,
                    ),
                "rise" to
                    mutableMapOf(
                        "value" to 215,
                        "predicted" to true,
                    ),
                "shoulder" to
                    mutableMapOf(
                        "value" to 370,
                        "predicted" to true,
                    ),
                "shoulder_height" to
                    mutableMapOf(
                        "value" to 1240,
                        "predicted" to true,
                    ),
                "ankle_height" to mapOf("value" to 0, "predicted" to true),
                "underbust" to mapOf("value" to 0, "predicted" to true),
                "bra_country" to
                    mutableMapOf(
                        "value" to "",
                        "predicted" to false,
                    ),
                "bra_cup" to
                    mutableMapOf(
                        "value" to "",
                        "predicted" to false,
                    ),
                "bra_band" to
                    mutableMapOf(
                        "value" to 0,
                        "predicted" to false,
                    ),
            ),
        )
        val items = actualApiRequest.params["items"] as Array<Map<String, Any>>
        for (item in items) {
            assertThat(item["ext_product_id"]).isEqualTo("694")
            assertThat(item["product_type"]).isEqualTo("jacket")
            assertThat(item["item_sizes_orig"]).isEqualTo(
                mutableMapOf(
                    "38" to
                        mutableMapOf(
                            "bust" to 660,
                            "sleeve" to 845,
                            "height" to 760,
                        ),
                    "36" to
                        mutableMapOf(
                            "bust" to 645,
                            "sleeve" to 825,
                            "height" to 750,
                        ),
                ),
            )
            assertThat(item["additional_info"]).isEqualTo(
                mutableMapOf(
                    "fit" to "regular",
                    "sizes" to
                        mutableMapOf(
                            "38" to
                                mutableMapOf(
                                    "bust" to 660,
                                    "sleeve" to 845,
                                    "height" to 760,
                                ),
                            "36" to
                                mutableMapOf(
                                    "bust" to 645,
                                    "sleeve" to 825,
                                    "height" to 750,
                                ),
                        ),
                    "gender" to "female",
                    "brand" to "virtusize",
                    "model_info" to
                        mutableMapOf(
                            "waist" to 56,
                            "bust" to 78,
                            "size" to "38",
                            "hip" to 85,
                            "height" to 165,
                        ),
                    "style" to "fashionable",
                    "item_measurements" to JSONObject.NULL,
                ),
            )
            assertThat(item["fit_adjust"]).isEqualTo(JSONObject.NULL)
        }
    }
}
