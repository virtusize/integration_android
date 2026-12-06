package com.virtusize.android.data.local

import com.google.common.truth.Truth.assertThat
import com.virtusize.android.data.remote.Measurement
import com.virtusize.android.data.remote.Product
import com.virtusize.android.data.remote.ProductSize
import com.virtusize.android.data.remote.ProductType
import com.virtusize.android.data.remote.StoreProductAdditionalInfo
import com.virtusize.android.data.remote.StoreProductMeta
import com.virtusize.android.data.remote.UserBodyProfile
import com.virtusize.android.fixtures.ProductFixtures
import com.virtusize.android.fixtures.TestFixtures
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Before
import org.junit.Test

internal class BodyProfileRecommendedSizeParamsTests {
    private var productTypes = mutableListOf<ProductType>()

    @Before
    fun setup() {
        productTypes = ProductFixtures.productTypes()
    }

    @Test
    fun testCreateAdditionalInfoParams_fullInfo_getExpectedRequestBodyString() {
        val bodyProfileRecommendedSizeParams =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(),
                TestFixtures.userBodyProfile,
            )
        val actualAdditionalInfoParams =
            bodyProfileRecommendedSizeParams.createAdditionalInfoParams()
        assertThat(actualAdditionalInfoParams).containsExactly(
            "fit", "regular",
            "sizes", bodyProfileRecommendedSizeParams.createItemSizesParams(),
            "gender", "female",
            "model_info", mapOf("waist" to 56, "bust" to 78, "size" to "38", "hip" to 85, "height" to 165),
            "style", "fashionable",
            "brand", "virtusize",
            "item_measurements", JSONObject.NULL,
        )
    }

    @Test
    fun testCreateAdditionalInfoParams_hasEmptyValues_getExpectedRequestBodyString() {
        val bodyProfileRecommendedSizeParams =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(
                    sizeList = mutableListOf(),
                    brand = "",
                    modelInfo = null,
                    gender = null,
                ),
                TestFixtures.userBodyProfile,
            )
        val actualAdditionalInfoParams =
            bodyProfileRecommendedSizeParams.createAdditionalInfoParams()
        assertThat(actualAdditionalInfoParams).containsExactly(
            "fit", "regular",
            "sizes", emptyMap<String, Any>(),
            "gender", JSONObject.NULL,
            "style", "fashionable",
            "brand", "",
            "item_measurements", JSONObject.NULL,
        )
    }

    @Test
    fun testCreateBodyDataParams_getExpectedRequestBodyString() {
        val bodyProfileRecommendedSizeParams =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(),
                TestFixtures.userBodyProfile,
            )
        val bodyDataParams = bodyProfileRecommendedSizeParams.createBodyDataParams()
        val actual = JSONObject(bodyDataParams)
        val expected =
            JSONObject(
                """
                {
                  "armpit_height": {
                    "value": 1130,
                    "predicted": true
                  },
                  "shoulder_height": {
                    "value": 1240,
                    "predicted": true
                  },
                  "chest": {
                    "value": 760,
                    "predicted": true
                  },
                  "bust_width": {
                    "value": 245,
                    "predicted": true
                  },
                  "hip_height": {
                    "value": 750,
                    "predicted": true
                  },
                  "thigh": {
                    "value": 480,
                    "predicted": true
                  },
                  "knee_height": {
                    "value": 395,
                    "predicted": true
                  },
                  "head_height": {
                    "value": 215,
                    "predicted": true
                  },
                  "hip_width": {
                    "value": 300,
                    "predicted": true
                  },
                  "neck": {
                    "value": 300,
                    "predicted": true
                  },
                  "hip": {
                    "value": 830,
                    "predicted": true
                  },
                  "waist_width": {
                    "value": 225,
                    "predicted": true
                  },
                  "waist_height": {
                    "value": 920,
                    "predicted": true
                  },
                  "shoulder_width": {
                    "value": 340,
                    "predicted": true
                  },
                  "bicep": {
                    "value": 220,
                    "predicted": true
                  },
                  "inseam": {
                    "value": 700,
                    "predicted": true
                  },
                  "sleeve": {
                    "value": 720,
                    "predicted": true
                  },
                  "bust": {
                    "value": 755,
                    "predicted": true
                  },
                  "waist": {
                    "value": 630,
                    "predicted": true
                  },
                  "rise": {
                    "value": 215,
                    "predicted": true
                  },
                  "shoulder": {
                    "value": 370,
                    "predicted": true
                  },
                  "sleeve_length": {
                    "value": 520,
                    "predicted": true
                  },
                  "ankle_height": {
                    "value": 0,
                    "predicted": true
                  },
                  "underbust": {
                    "value": 0,
                    "predicted": true
                  },
                  "bra_country": {
                    "value": "",
                    "predicted": false
                  },
                  "bra_cup": {
                    "value": "",
                    "predicted": false
                  },
                  "bra_band": {
                    "value": 0,
                    "predicted": false
                  }
                }
                """.trimIndent(),
            )
        assertThat(actual.length()).isEqualTo(expected.length())
        val keys = expected.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            assertThat(actual.getJSONObject(key).get("value")).isEqualTo(expected.getJSONObject(key).get("value"))
            assertThat(actual.getJSONObject(key).get("predicted")).isEqualTo(expected.getJSONObject(key).get("predicted"))
        }
    }

    @Test
    fun testCreateItemSizesParams_getExpectedRequestBodyString() {
        val bodyProfileRecommendedSizeParams =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(),
                TestFixtures.userBodyProfile,
            )
        val itemSizesParams = bodyProfileRecommendedSizeParams.createItemSizesParams()
        assertThat(itemSizesParams).containsExactly(
            "36", mapOf("bust" to 645, "sleeve" to 825, "height" to 750),
            "38", mapOf("bust" to 660, "sleeve" to 845, "height" to 760),
        ).inOrder()
    }

    @Test
    fun testBodyProfileRecommendedSizeParams_getExpectedRequestBodyString() {
        val bodyProfileRecommendedSizeParams =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(),
                TestFixtures.userBodyProfile,
            )
        val bodyProfileRecommendedSizeParamsMap = bodyProfileRecommendedSizeParams.paramsToMap()
        assertThat(bodyProfileRecommendedSizeParamsMap["user_gender"]).isEqualTo("female")
        assertThat(bodyProfileRecommendedSizeParamsMap["user_weight"]).isEqualTo(50)
        assertThat(bodyProfileRecommendedSizeParamsMap["user_height"]).isEqualTo(1630)
        assertThat(bodyProfileRecommendedSizeParamsMap["body_data"]).isEqualTo(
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
        val items = bodyProfileRecommendedSizeParamsMap["items"] as Array<Map<String, Any>>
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
            assertThat((item["item_sizes_orig"] as Map<*, *>).keys.toList())
                .containsExactly("36", "38")
                .inOrder()
            assertThat(((item["additional_info"] as Map<*, *>)["sizes"] as Map<*, *>).keys.toList())
                .containsExactly("36", "38")
                .inOrder()
        }
    }

    @Test
    fun testBodyProfileRecommendedSizeParams_kidPayload_hasExpectedKeys() {
        val bodyProfileRecommendedSizeParams =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(gender = "girl"),
                TestFixtures.userBodyProfile,
            )
        val params = bodyProfileRecommendedSizeParams.paramsToMapKid()
        assertThat(params["ext_product_id"]).isEqualTo("694")
        @Suppress("UNCHECKED_CAST")
        val product = params["product"] as Map<String, Any>
        assertThat(product["gender"]).isEqualTo("girl")
        assertThat(product["productType"]).isEqualTo("jacket")
        @Suppress("UNCHECKED_CAST")
        val user = params["user"] as Map<String, Any>
        assertThat(user["height"]).isEqualTo(1630)
        assertThat(user["weight"]).isEqualTo(50)
        assertThat(user["age"]).isEqualTo(32)
    }

    @Test
    fun testBodyProfileRecommendedSizeParams_kidPayload_matchesWidgetPayload() {
        val userBodyProfile =
            TestFixtures.kidsPredictInputs.applyingPredictedMeasurements(
                mapOf("hipWidth" to 195, "ankleHeight" to 50, "bust" to 535, "sleeveLength" to 345.0, "unknown" to null),
            )
        val params =
            BodyProfileRecommendedSizeParams(
                productTypes,
                ProductFixtures.storeProduct(gender = "kids"),
                userBodyProfile,
            ).paramsToMapKid()

        // The web widget sends product, user and ext_product_id
        assertThat(params.keys.toList()).isEqualTo(listOf("product", "user", "ext_product_id"))
        @Suppress("UNCHECKED_CAST")
        val product = params["product"] as Map<String, Any>
        assertThat(product["brand"]).isEqualTo("Virtusize")
        assertThat(product["gender"]).isEqualTo("kids")
        assertThat(product["productType"]).isEqualTo("jacket")
        // sizeNames and size_measurements are in JavaScript object key order (numeric ascending)
        assertThat(product["sizeNames"]).isEqualTo(listOf("36", "38"))
        @Suppress("UNCHECKED_CAST")
        val sizeMeasurements = product["size_measurements"] as Map<String, Map<String, Int>>
        assertThat(sizeMeasurements.keys.toList()).isEqualTo(listOf("36", "38"))
        // size_measurements is additionalInfo.sizes as-is: camelCase names, no snake_case conversion
        assertThat(sizeMeasurements["36"]).isEqualTo(mapOf("height" to 750, "bust" to 645, "sleeve" to 825))

        @Suppress("UNCHECKED_CAST")
        val user = params["user"] as Map<String, Any>
        assertThat(user["gender"]).isEqualTo("boy")
        assertThat(user["height"]).isEqualTo(1070)
        assertThat(user["weight"]).isEqualTo(17)
        assertThat(user["age"]).isEqualTo(5)
        // bodyData keeps the camelCase names returned by the predict API and adds no "chest" alias
        @Suppress("UNCHECKED_CAST")
        val bodyData = user["bodyData"] as Map<String, Map<String, Any>>
        assertThat(bodyData.keys.toList()).isEqualTo(listOf("ankleHeight", "bust", "hipWidth", "sleeveLength"))
        assertThat(bodyData["hipWidth"]).isEqualTo(mapOf("value" to 195, "predicted" to true))
        assertThat(bodyData["sleeveLength"]?.get("value")).isEqualTo(345)
    }

    @Test
    fun testBodyProfileRecommendedSizeParams_kidPayload_omitsSizeMeasurementsWhenItemMeasurementsIsFalse() {
        val storeProduct = ProductFixtures.storeProduct(gender = "girl")
        val additionalInfo = storeProduct.storeProductMeta!!.additionalInfo!!.copy(itemMeasurements = false)
        storeProduct.storeProductMeta = storeProduct.storeProductMeta!!.copy(additionalInfo = additionalInfo)

        val params =
            BodyProfileRecommendedSizeParams(productTypes, storeProduct, TestFixtures.userBodyProfile).paramsToMapKid()

        @Suppress("UNCHECKED_CAST")
        val product = params["product"] as Map<String, Any>
        assertThat(product.containsKey("size_measurements")).isFalse()
        assertThat(product["sizeNames"]).isEqualTo(listOf("36", "38"))
    }

    @Test
    fun itemMetadataUsesWebDefaultsAndPreservesChartOrderAndOptionalValues() {
        val catalogSizes =
            listOf(
                ProductSize("J/XS", setOf(Measurement("frontRise", 245))),
                ProductSize("M", emptySet()),
                ProductSize("39", emptySet()),
                ProductSize("36", emptySet()),
            )
        val product = ProductFixtures.storeProduct(sizeList = catalogSizes)
        val meta = product.storeProductMeta!!
        val clientOrder = JSONArray("""["M","36","J/XS","39"]""")
        val sizetable = JSONObject("""{"locale":"ja","tables":["jp",2]}""")
        val info =
            meta.additionalInfo!!.copy(
                brand = "",
                gender = "",
                fit = "",
                style = "",
                sizes = linkedSetOf(catalogSizes[1], catalogSizes[2], catalogSizes[0], catalogSizes[3]),
                modelInfo = mapOf("height" to 0, "size" to "M"),
                itemMeasurements = false,
                sizetable = sizetable,
                sizingRegion = 2,
                noVisor = true,
                clientSizeOrder = clientOrder,
                fitAdjust = 1.5,
            )
        product.storeProductMeta = meta.copy(additionalInfo = info, brand = "Top Brand", gender = "unisex")
        val profile = TestFixtures.userBodyProfile.copy(weight = "  +56.9 kg")
        val params = BodyProfileRecommendedSizeParams(productTypes, product, profile).paramsToMap()
        val item = (params["items"] as Array<*>).single() as Map<*, *>
        val additional = item["additional_info"] as Map<*, *>
        assertThat(params["user_weight"]).isEqualTo(56)
        assertThat(item["fit_adjust"]).isEqualTo(1.5)
        assertThat(additional["brand"]).isEqualTo("top brand")
        assertThat(additional["gender"]).isEqualTo("unisex")
        assertThat(additional["fit"]).isEqualTo("regular")
        assertThat(additional["style"]).isEqualTo("")
        assertThat(additional["item_measurements"]).isEqualTo(false)
        assertThat(additional.containsKey("model_info")).isFalse()
        assertThat(additional.containsKey("fit_adjust")).isFalse()
        assertThat(additional["sizetable"]).isEqualTo(mapOf("locale" to "ja", "tables" to listOf("jp", 2)))
        assertThat(additional["sizing_region"]).isEqualTo(2)
        assertThat(additional["no_visor"]).isEqualTo(true)
        assertThat(additional["client_size_order"]).isEqualTo(listOf("M", "36", "J/XS", "39"))
        val additionalSizes = additional["sizes"] as Map<*, *>
        assertThat(additionalSizes.keys).containsExactly("36", "39", "M", "J/XS").inOrder()
        assertThat(additionalSizes["J/XS"]).isEqualTo(mapOf("front_rise" to 245))
        assertThat((item["item_sizes_orig"] as Map<*, *>).keys).containsExactly("36", "39", "J/XS", "M").inOrder()

        product.storeProductMeta =
            meta.copy(additionalInfo = info.copy(sizetable = false, sizingRegion = "", noVisor = 0, clientSizeOrder = null))
        val defaults = BodyProfileRecommendedSizeParams(productTypes, product, profile).createAdditionalInfoParams()
        assertThat(defaults.keys).containsNoneOf("sizetable", "sizing_region", "no_visor", "client_size_order")
    }

    @Test
    fun itemBodyDefaultsIgnoreUnknownAndChestOnlyMeasurements() {
        val profile =
            TestFixtures.userBodyProfile.copy(
                weight = "not a weight",
                bodyData = setOf(Measurement("chest", 760), Measurement("footLength", 235), Measurement("ankleHeight", 123)),
                braSize = mapOf("country" to "JP", "cup" to "B", "band" to 70.5, "extraField" to "unused"),
            )
        val params = BodyProfileRecommendedSizeParams(productTypes, ProductFixtures.storeProduct(), profile).paramsToMap()
        assertThat(params["user_weight"]).isEqualTo(0)
        val body = params["body_data"] as Map<*, *>
        assertThat(body.size).isEqualTo(27)
        assertThat(body.keys).containsNoneOf("foot_length", "bra_extra_field")
        assertThat(body["chest"]).isEqualTo(mapOf("value" to 0, "predicted" to true))
        assertThat(body["ankle_height"]).isEqualTo(mapOf("value" to 123, "predicted" to true))
        assertThat(body["bra_country"]).isEqualTo(mapOf("value" to "JP", "predicted" to false))
        assertThat(body["bra_cup"]).isEqualTo(mapOf("value" to "B", "predicted" to false))
        assertThat(body["bra_band"]).isEqualTo(mapOf("value" to 705.0, "predicted" to false))
    }

    @Test
    fun testParamsToMapShoe_matchesWebWidget() {
        val size = ProductSize("26&#46;5", setOf(Measurement("footLength", 265), Measurement("width", 106)))
        val product =
            Product(
                id = 1,
                sizes = listOf(size),
                externalId = "OQZ28",
                productType = 17,
                name = "Adizero",
                cloudinaryPublicId = "",
                storeId = 2,
                storeProductMeta =
                    StoreProductMeta(
                        id = 1,
                        additionalInfo =
                            StoreProductAdditionalInfo(
                                brand = "Adidas Performance",
                                gender = "male",
                                sizes = setOf(size),
                                modelInfo = mapOf("height" to 175, "size" to "26.5"),
                                fit = "regular",
                                style = "regular",
                                brandSizing = null,
                                category = "boots",
                                widthType = "wide",
                                frontShape = "round",
                                sizingRegion = "jp",
                                noVisor = true,
                                fitAdjust = 2,
                            ),
                        brand = "adidas performance",
                        gender = "male",
                    ),
            )
        val profile =
            UserBodyProfile(
                gender = "female",
                age = 38,
                height = 1610,
                weight = "56.00",
                bodyData = setOf(Measurement("waist", 715), Measurement("footLength", 235), Measurement("footWidth", 95)),
                footwearData =
                    mapOf(
                        "type" to JSONObject.NULL,
                        "size" to "26.5",
                        "toeShape" to "greek",
                        "footWidth" to "wide",
                        "brand" to "adidas",
                        "footLength" to 235,
                    ),
            )

        val builder = BodyProfileRecommendedSizeParams(productTypes, product, profile)
        val params = builder.paramsToMapShoe()

        assertThat(params.keys.toList()).isEqualTo(
            listOf(
                "region",
                "additional_info",
                "body_data",
                "footwear_data",
                "item_sizes_orig",
                "user_gender",
                "product_name",
            ),
        )
        assertThat(params["region"]).isEqualTo("jp")
        assertThat(params["product_name"]).isEqualTo("")
        assertThat(params.containsKey("user_height")).isFalse()
        assertThat(params.containsKey("product_type")).isFalse()
        assertThat(params.containsKey("ext_product_id")).isFalse()

        @Suppress("UNCHECKED_CAST")
        val info = params["additional_info"] as Map<String, Any?>
        assertThat(info["brand"]).isEqualTo("adidas performance")
        assertThat(info["category"]).isEqualTo("boots")
        assertThat(info["width_type"]).isEqualTo("wide")
        assertThat(info["front_shape"]).isEqualTo("round")
        assertThat(info["sizing_region"]).isEqualTo("jp")
        assertThat(info["model_info"]).isEqualTo(mapOf("height" to 175, "size" to "26.5"))
        assertThat(info["item_measurements"]).isEqualTo(JSONObject.NULL)
        assertThat(info.keys).containsNoneOf("no_visor", "fit_adjust", "client_size_order", "sizetable")
        val chart = mapOf("26.5" to mapOf("foot_length" to 265, "width" to 106))
        assertThat(info["sizes"]).isEqualTo(chart)
        assertThat(params["item_sizes_orig"]).isEqualTo(chart)

        @Suppress("UNCHECKED_CAST")
        val body = params["body_data"] as Map<String, Any?>
        assertThat(body).isEqualTo(builder.paramsToMap()["body_data"])
        assertThat(body.size).isEqualTo(27)
        assertThat(body.containsKey("foot_length")).isFalse()
        assertThat(body.containsKey("foot_width")).isFalse()

        @Suppress("UNCHECKED_CAST")
        val footwear = params["footwear_data"] as Map<String, Any?>
        assertThat(footwear.keys).containsExactly("brand", "size", "type", "foot_width", "toe_shape").inOrder()
        assertThat(footwear["type"]).isEqualTo("sneakers")
        assertThat(footwear["foot_width"]).isEqualTo("wide")
        assertThat(footwear["toe_shape"]).isEqualTo("greek")

        product.storeProductMeta = product.storeProductMeta!!.copy(additionalInfo = null)
        val sparse = profile.copy(footwearData = mapOf("shoeStyle" to "loafers", "type" to "boots"))
        val defaults = BodyProfileRecommendedSizeParams(productTypes, product, sparse).paramsToMapShoe()
        assertThat(defaults["footwear_data"]).isEqualTo(
            mapOf("brand" to "", "size" to "", "foot_width" to "", "toe_shape" to "", "type" to "loafers"),
        )
        assertThat(defaults["additional_info"]).isEqualTo(
            mapOf(
                "brand" to "", "gender" to JSONObject.NULL, "fit" to "regular", "style" to "",
                "item_measurements" to JSONObject.NULL, "sizes" to emptyMap<String, Any>(),
            ),
        )
    }

    @Test
    fun shoeFootwearAcceptsSnakeCaseAliasesAndIgnoresNonStringTypes() {
        fun footwear(vararg fields: Pair<String, Any>): Map<*, *> {
            val profile = TestFixtures.userBodyProfile.copy(footwearData = mapOf(*fields))
            val params = BodyProfileRecommendedSizeParams(productTypes, ProductFixtures.storeProduct(), profile).paramsToMapShoe()
            return params["footwear_data"] as Map<*, *>
        }

        assertThat(footwear("shoeSize" to "", "shoe_size" to 26.5, "shoeStyle" to 1, "shoe_style" to "boots", "type" to "loafers"))
            .containsAtLeast("size", 26.5, "type", "boots")
        assertThat(footwear("size" to "25", "shoe_size" to "27", "shoe_style" to "", "type" to "loafers"))
            .containsAtLeast("size", "25", "type", "loafers")
        assertThat(footwear("shoe_style" to true, "type" to JSONObject()))
            .containsAtLeast("size", "", "type", "sneakers")
    }
}
