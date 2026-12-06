package com.virtusize.android.data.parsers

import com.virtusize.android.data.remote.BrandSizing
import com.virtusize.android.data.remote.ProductSize
import com.virtusize.android.data.remote.StoreProductAdditionalInfo
import org.json.JSONObject

/**
 * This class parses a JSONObject to the [StoreProductAdditionalInfo] object
 */
internal class StoreProductAdditionalInfoJsonParser :
    VirtusizeJsonParser<StoreProductAdditionalInfo> {
    override fun parse(json: JSONObject): StoreProductAdditionalInfo? {
        if (json.length() == 0) return null

        val brand = JsonUtils.optString(json, FIELD_BRAND)
        val gender = JsonUtils.optNullableString(json, FIELD_GENDER)
        val sizes =
            json.optJSONObject(FIELD_SIZES)?.let { chart ->
                chart.keys().asSequence().mapNotNull { label ->
                    chart.optJSONObject(label)?.let {
                        ProductSize(label, JsonUtils.jsonObjectToMeasurements(it))
                    }
                }.toSet()
            }.orEmpty()
        var modelInfo = mutableMapOf<String, Any>()
        json.optJSONObject(FIELD_MODEL_INFO)?.let {
            modelInfo = JsonUtils.jsonObjectToMap(it)
        }
        val fit = JsonUtils.optString(json, FIELD_FIT)
        val style = JsonUtils.optString(json, FIELD_STYLE)
        var brandSizing: BrandSizing? = null
        json.optJSONObject(FIELD_BRAND_SIZING)?.let {
            brandSizing = BrandSizingJsonParser().parse(it)
        }
        val itemMeasurements = json.opt(FIELD_ITEM_MEASUREMENTS) ?: json.opt(FIELD_ITEM_MEASUREMENTS_SNAKE)
        return StoreProductAdditionalInfo(
            brand,
            gender,
            sizes,
            modelInfo,
            fit,
            style,
            brandSizing,
            itemMeasurements = itemMeasurements as? Boolean,
            category = json.opt(FIELD_CATEGORY) as? String,
            widthType = (json.opt(FIELD_WIDTH_TYPE) as? String) ?: (json.opt(FIELD_WIDTH_TYPE_SNAKE) as? String),
            frontShape = (json.opt(FIELD_FRONT_SHAPE) as? String) ?: (json.opt(FIELD_FRONT_SHAPE_SNAKE) as? String),
            sizetable = json.opt("sizetable"),
            sizingRegion = json.opt("sizingRegion") ?: json.opt("sizing_region"),
            noVisor = json.opt("noVisor") ?: json.opt("no_visor"),
            clientSizeOrder = json.opt("clientSizeOrder") ?: json.opt("client_size_order"),
            fitAdjust = json.opt("fitAdjust") ?: json.opt("fit_adjust"),
            hasItemMeasurements = json.has(FIELD_ITEM_MEASUREMENTS) || json.has(FIELD_ITEM_MEASUREMENTS_SNAKE),
        )
    }

    private companion object {
        const val FIELD_ITEM_MEASUREMENTS = "itemMeasurements"
        const val FIELD_ITEM_MEASUREMENTS_SNAKE = "item_measurements"
        const val FIELD_BRAND = "brand"
        const val FIELD_GENDER = "gender"
        const val FIELD_SIZES = "sizes"
        const val FIELD_MODEL_INFO = "modelInfo"
        const val FIELD_FIT = "fit"
        const val FIELD_STYLE = "style"
        const val FIELD_BRAND_SIZING = "brandSizing"
        const val FIELD_CATEGORY = "category"
        const val FIELD_WIDTH_TYPE = "widthType"
        const val FIELD_WIDTH_TYPE_SNAKE = "width_type"
        const val FIELD_FRONT_SHAPE = "frontShape"
        const val FIELD_FRONT_SHAPE_SNAKE = "front_shape"
    }
}
