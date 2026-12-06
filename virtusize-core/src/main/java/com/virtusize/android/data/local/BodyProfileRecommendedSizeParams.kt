package com.virtusize.android.data.local

import com.virtusize.android.data.remote.Product
import com.virtusize.android.data.remote.ProductSize
import com.virtusize.android.data.remote.ProductType
import com.virtusize.android.data.remote.UserBodyProfile
import com.virtusize.android.util.sortedLikeJavaScriptObjectKeys
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The class that wraps the parameters for the API request of getting the recommended size based on the user's body profile
 *
 * @param productTypes the list of available [ProductType]
 * @param storeProduct the store product info in the type of [Product]
 * @param userBodyProfile the user body profile
 * @see ProductType
 * @see Product
 * @see UserBodyProfile
 */
internal data class BodyProfileRecommendedSizeParams(
    private val productTypes: List<ProductType>,
    private val storeProduct: Product,
    private val userBodyProfile: UserBodyProfile,
) {
    /**
     * Returns the Aoyama `/item` request body.
     */
    fun paramsToMap(): Map<String, Any> =
        linkedMapOf(
            "app_origin" to APP_ORIGIN_ANDROID,
            PARAM_BODY_DATA to createBodyDataParams(),
            PARAM_USER_GENDER to userBodyProfile.gender,
            PARAM_USER_HEIGHT to userBodyProfile.height,
            PARAM_USER_WEIGHT to itemWeight(),
            PARAM_USER_AGE to userBodyProfile.age,
            PARAM_ITEMS to arrayOf(createItemsParams()),
        )

    fun paramsToMapShoe(): Map<String, Any> =
        linkedMapOf(
            PARAM_REGION to "jp",
            PARAM_ADDITIONAL_INFO to createAdditionalInfoParams(shoe = true),
            PARAM_BODY_DATA to createBodyDataParams(),
            PARAM_FOOTWEAR_DATA to createFootwearDataParams(),
            PARAM_ITEM_SIZES to createItemSizesParams(shoe = true),
            PARAM_USER_GENDER to userBodyProfile.gender,
            PARAM_PRODUCT_NAME to "",
        )

    /**
     * Returns the map that represents the kids size recommendation API request body.
     * Matches the Aoyama widget payload for `/kid`.
     *
     * The `/kid` API result depends on the order of `sizeNames` and of the `size_measurements` keys,
     * so both are emitted in the order the web widget sends (see [sortedLikeJavaScriptObjectKeys]).
     * All maps are insertion-ordered, which [org.json.JSONObject] preserves on Android.
     */
    fun paramsToMapKid(): Map<String, Any> {
        val productCheck = storeProduct.recommendationProductCheckData
        val pdc = productCheck?.jsonString?.let { runCatching { JSONObject(it).optJSONObject("data") }.getOrNull() }
        val meta = storeProduct.storeProductMeta
        val additionalInfo = meta?.additionalInfo
        val productTypeName =
            pdc?.opt("productTypeName") ?: productCheck?.data?.productTypeName?.ifEmpty { null }
                ?: productTypes.find { it.id == storeProduct.productType }?.name.orEmpty()
        val gender =
            pdc?.opt("gender") ?: additionalInfo?.gender?.ifEmpty { null } ?: meta?.gender.orEmpty()
        val brand =
            pdc?.opt("brand") ?: additionalInfo?.brand?.ifEmpty { null } ?: meta?.brand.orEmpty()

        // The web widget sends `additionalInfo.sizes` as-is (e.g. only height/bust/sleeve),
        // not the full product size list. A missing flag defaults to true.
        val sizeMeasurements =
            additionalInfo?.sizes
                ?.takeIf {
                    additionalInfo.itemMeasurements ?: !additionalInfo.hasItemMeasurements
                }
                ?.associate { size -> size.name to size.measurements.associate { it.name to it.millimeter } }
                ?.withJavaScriptKeyOrder()

        val productSizeNames = storeProduct.sizes.map { it.name }.filter { it.isNotEmpty() }
        val sizeNames =
            when (val pdcSizes = pdc?.opt("sizeNames")) {
                is JSONObject -> pdcSizes.keys().asSequence().toList()
                is JSONArray -> (0 until pdcSizes.length()).map { it.toString() }
                else -> productSizeNames.ifEmpty { sizeMeasurements?.keys?.toList().orEmpty() }
            }.distinct().sortedLikeJavaScriptObjectKeys()
        val weight = userBodyProfile.weight.toFloatOrNull()?.let { Math.round(it) }

        val productParams =
            linkedMapOf<String, Any>(
                PARAM_KID_BRAND to brand,
                PARAM_GENDER to gender,
                PARAM_KID_PRODUCT_TYPE to productTypeName,
                PARAM_KID_SIZE_NAMES to sizeNames,
            )
        sizeMeasurements?.let { productParams[PARAM_KID_SIZE_MEASUREMENTS] = it }

        val userParams =
            linkedMapOf<String, Any>(
                PARAM_GENDER to userBodyProfile.gender,
                PARAM_KID_USER_HEIGHT to userBodyProfile.height,
            )
        weight?.let { userParams[PARAM_KID_USER_WEIGHT] = it }
        userParams[PARAM_KID_USER_AGE] = userBodyProfile.age
        userParams[PARAM_KID_BODY_DATA] = createKidBodyDataParams()

        return linkedMapOf(
            PARAM_KID_PRODUCT to productParams,
            PARAM_KID_USER to userParams,
            PARAM_EXTERNAL_PRODUCT_ID to (storeProduct.externalId ?: ""),
        )
    }

    /**
     * Creates the map that represents the kid's body data for the `/kid` payload.
     * Unlike the `/item` payload, the web widget sends the measurement names as they come
     * from the predict API (camelCase, e.g. "hipWidth") and does not add the "chest" alias.
     */
    private fun createKidBodyDataParams(): Map<String, Any> =
        userBodyProfile.bodyData
            .sortedBy { it.name }
            .associate {
                it.name to
                    linkedMapOf(
                        PARAM_BODY_MEASUREMENT_VALUE to it.millimeter,
                        PARAM_BODY_MEASUREMENT_PREDICTED to true,
                    )
            }

    private fun createItemsParams(): Map<String, Any> =
        linkedMapOf(
            PARAM_ITEM_SIZES to createItemSizesParams(),
            PARAM_PRODUCT_TYPE to
                toSnakeCase(productTypes.find { it.id == storeProduct.productType }?.name ?: ""),
            PARAM_ADDITIONAL_INFO to createAdditionalInfoParams(),
            PARAM_EXTERNAL_PRODUCT_ID to (storeProduct.externalId ?: ""),
            PARAM_FIT_ADJUST to storeProduct.storeProductMeta?.additionalInfo?.fitAdjust.truthyOrNull().toWireJson(),
        )

    // The widget uses parseInt(weight) || 0 for the cached profile.
    private fun itemWeight(): Number {
        val input = userBodyProfile.weight.trimStart { it.isWhitespace() || it == '\uFEFF' }
        val negative = input.startsWith('-')
        val unsigned = input.removePrefix("-").let { if (negative) it else it.removePrefix("+") }
        val hex = unsigned.startsWith("0x", ignoreCase = true)
        val digits =
            if (hex) {
                unsigned.drop(2).takeWhile { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            } else {
                unsigned.takeWhile { it in '0'..'9' }
            }
        val signed = if (negative) "-$digits" else digits
        val radix = if (hex) 16 else 10
        return signed.toIntOrNull(radix)
            ?: signed.toBigIntegerOrNull(radix)?.toDouble()?.takeIf { it.isFinite() }
            ?: 0
    }

    fun createAdditionalInfoParams(shoe: Boolean = false): Map<String, Any> {
        val meta = storeProduct.storeProductMeta
        val info = meta?.additionalInfo
        val brand =
            info?.brand?.ifEmpty { null } ?: meta?.brand?.takeUnless { shoe }.orEmpty()
        val gender =
            info?.gender?.ifEmpty { null } ?: meta?.gender?.takeUnless { shoe || it.isEmpty() }
        return linkedMapOf(
            PARAM_BRAND to brand.lowercase(),
            PARAM_FIT to (info?.fit?.ifEmpty { null } ?: "regular"),
            PARAM_SIZES to info?.sizes.orEmpty().toSizeChart(shoe),
            PARAM_STYLE to info?.style.orEmpty(),
            PARAM_GENDER to (gender ?: JSONObject.NULL),
            PARAM_ITEM_MEASUREMENTS to (info?.itemMeasurements ?: JSONObject.NULL),
        ).apply {
            info?.modelInfo
                ?.takeIf { it["height"].truthyOrNull() != null && it["size"].truthyOrNull() != null }
                ?.let { put(PARAM_MODEL_INFO, it.toWireJson()) }
            if (shoe) {
                info?.category?.let { put(PARAM_CATEGORY, it) }
                info?.widthType?.let { put(PARAM_WIDTH_TYPE, it) }
                info?.frontShape?.let { put(PARAM_FRONT_SHAPE, it) }
                info?.sizingRegion?.let { put(PARAM_SIZING_REGION, it.toWireJson()) }
            } else {
                info?.sizetable.truthyOrNull()?.let { put(PARAM_SIZETABLE, it.toWireJson()) }
                info?.sizingRegion.truthyOrNull()?.let { put(PARAM_SIZING_REGION, it.toWireJson()) }
                info?.noVisor.truthyOrNull()?.let { put(PARAM_NO_VISOR, it.toWireJson()) }
                info?.clientSizeOrder.truthyOrNull()?.let { put(PARAM_CLIENT_SIZE_ORDER, it.toWireJson()) }
            }
        }
    }

    // Apply this only to metadata values; the chart builder keeps size labels verbatim.
    private fun Any?.toWireJson(): Any =
        when (this) {
            is JSONObject -> keys().asSequence().associateWith { opt(it) }.snakeCaseJsonObject()
            is Map<*, *> -> entries.associate { (key, value) -> key.toString() to value }.snakeCaseJsonObject()
            is JSONArray -> List(length()) { opt(it).toWireJson() }
            is Collection<*> -> map { it.toWireJson() }
            is Array<*> -> map { it.toWireJson() }
            else -> this ?: JSONObject.NULL
        }

    private fun Map<String, Any?>.snakeCaseJsonObject(): Map<String, Any> =
        withJavaScriptKeyOrder().mapValuesTo(linkedMapOf()) { (_, value) -> value.toWireJson() }.apply {
            // Aoyama renames a property by assigning its new key and deleting the old key.
            keys.toList().forEach { key ->
                val snakeKey = toSnakeCase(key)
                if (snakeKey != key) {
                    put(snakeKey, getValue(key))
                    remove(key)
                }
            }
        }

    private fun Any?.truthyOrNull(): Any? =
        when (this) {
            null, JSONObject.NULL, false, "" -> null
            is Number -> takeUnless { toDouble() == 0.0 || toDouble().isNaN() }
            else -> this
        }

    private fun createFootwearDataParams(): Map<String, Any> {
        val data = userBodyProfile.footwearData
        fun field(vararg keys: String): Any = keys.firstNotNullOfOrNull { data[it].truthyOrNull() } ?: ""

        val type =
            listOf("shoeStyle", "shoe_style", "type").firstNotNullOfOrNull { key ->
                (data[key] as? String)?.ifEmpty { null }
            } ?: "sneakers"
        return linkedMapOf(
            "brand" to field("brand"),
            "size" to field("size", "shoeSize", "shoe_size"),
            "type" to type,
            "foot_width" to field("footWidth", "foot_width"),
            "toe_shape" to field("toeShape", "toe_shape"),
        )
    }

    fun createBodyDataParams(): Map<String, Any> {
        val measurements = userBodyProfile.bodyData.associate { toSnakeCase(it.name) to it.millimeter }
        val body = BODY_MEASUREMENT_KEYS.associateWithTo(linkedMapOf()) { key ->
            val value = measurements[if (key == "chest") "bust" else key] ?: 0
            // These measurements are rounded in cm on web before being converted back to mm.
            val millimeters = if (key in AOYAMA_ROUNDED_BODY_MEASUREMENTS) (value / 10.0).roundToInt() * 10 else value
            bodyMeasurement(millimeters, predicted = true)
        }
        val bra = userBodyProfile.braSize
        val band =
            when (val value = bra?.get("band").truthyOrNull()) {
                is Int -> value * 10
                is Number -> value.toDouble() * 10
                else -> value ?: 0
            }
        body["bra_country"] = bodyMeasurement(bra?.get("country").truthyOrNull() ?: "", predicted = false)
        body["bra_cup"] = bodyMeasurement(bra?.get("cup").truthyOrNull() ?: "", predicted = false)
        body["bra_band"] = bodyMeasurement(band, predicted = false)
        return body
    }

    private fun bodyMeasurement(value: Any, predicted: Boolean): Map<String, Any> =
        linkedMapOf(PARAM_BODY_MEASUREMENT_VALUE to value, PARAM_BODY_MEASUREMENT_PREDICTED to predicted)

    fun createItemSizesParams(shoe: Boolean = false): Map<String, Any> =
        storeProduct.sizes.toSizeChart(shoe)

    private fun Iterable<ProductSize>.toSizeChart(shoe: Boolean): Map<String, Map<String, Int>> =
        associate { size ->
            val name = if (shoe) size.name.replace("&#46;", ".") else size.name
            name to size.measurements.associate { toSnakeCase(it.name) to it.millimeter }.withJavaScriptKeyOrder()
        }.withJavaScriptKeyOrder()

    /** The size API walks these objects in key order when two sizes share a fit score. */
    private fun <Value> Map<String, Value>.withJavaScriptKeyOrder(): Map<String, Value> {
        return keys.toList().sortedLikeJavaScriptObjectKeys().associateWith { getValue(it) }
    }

    private companion object {
        const val PARAM_ADDITIONAL_INFO = "additional_info"
        const val PARAM_BODY_DATA = "body_data"
        const val PARAM_ITEM_SIZES = "item_sizes_orig"
        const val PARAM_ITEMS = "items"
        const val PARAM_PRODUCT_TYPE = "product_type"
        const val PARAM_USER_GENDER = "user_gender"
        const val PARAM_USER_HEIGHT = "user_height"
        const val PARAM_USER_WEIGHT = "user_weight"
        const val PARAM_USER_AGE = "user_age"
        const val PARAM_EXTERNAL_PRODUCT_ID = "ext_product_id"
        const val PARAM_FOOTWEAR_DATA = "footwear_data"
        const val PARAM_PRODUCT_NAME = "product_name"
        const val PARAM_REGION = "region"
        const val PARAM_CATEGORY = "category"
        const val PARAM_WIDTH_TYPE = "width_type"
        const val PARAM_FRONT_SHAPE = "front_shape"

        const val PARAM_KID_PRODUCT = "product"
        const val PARAM_KID_USER = "user"
        const val PARAM_KID_BRAND = "brand"
        const val PARAM_KID_PRODUCT_TYPE = "productType"
        const val PARAM_KID_SIZE_NAMES = "sizeNames"
        const val PARAM_KID_SIZE_MEASUREMENTS = "size_measurements"
        const val PARAM_KID_USER_HEIGHT = "height"
        const val PARAM_KID_USER_WEIGHT = "weight"
        const val PARAM_KID_USER_AGE = "age"
        const val PARAM_KID_BODY_DATA = "bodyData"

        const val PARAM_BRAND = "brand"
        const val PARAM_FIT = "fit"
        const val PARAM_ITEM_MEASUREMENTS = "item_measurements"
        const val PARAM_FIT_ADJUST = "fit_adjust"
        const val PARAM_CLIENT_SIZE_ORDER = "client_size_order"
        const val PARAM_SIZETABLE = "sizetable"
        const val PARAM_SIZING_REGION = "sizing_region"
        const val PARAM_NO_VISOR = "no_visor"
        const val PARAM_SIZES = "sizes"
        const val PARAM_MODEL_INFO = "model_info"
        const val PARAM_GENDER = "gender"
        const val PARAM_STYLE = "style"

        const val PARAM_BODY_MEASUREMENT_VALUE = "value"
        const val PARAM_BODY_MEASUREMENT_PREDICTED = "predicted"
        val BODY_MEASUREMENT_KEYS =
            listOf(
                "shoulder", "bicep", "chest", "waist", "hip", "thigh", "inseam", "bust",
                "neck", "rise", "sleeve", "underbust", "hip_width", "bust_width", "hip_height",
                "head_height", "knee_height", "waist_width", "waist_height", "armpit_height",
                "sleeve_length", "shoulder_width", "shoulder_height", "ankle_height",
            )
        val AOYAMA_ROUNDED_BODY_MEASUREMENTS =
            setOf("shoulder", "bicep", "chest", "waist", "hip", "thigh", "inseam")
        val UPPERCASE = Regex("[A-Z]")

        const val APP_ORIGIN_ANDROID = 2
    }

    /**
     * Converts a camelCase or PascalCase string to snake_case
     */
    private fun toSnakeCase(input: String): String =
        UPPERCASE.replace(input) { "_${it.value.lowercase()}" }
}
