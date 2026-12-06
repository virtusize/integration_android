package com.virtusize.android.data.remote

/**
 * This class represents the additional info of a store product
 * @param brand the brand name
 * @param gender the gender for the product
 * @param sizes the size list of the product
 * @param modelInfo the model info
 * @param fit the general fit key
 * @param style the store product style
 * @param brandSizing the brand sizing info
 * @param itemMeasurements the catalog's flag for using `sizes` measurements
 * @param category shoe category, such as `sneakers`
 * @param widthType shoe last width, such as `wide`
 * @param frontShape shoe toe shape, such as `round`
 * @param hasItemMeasurements distinguishes an explicit JSON null from an absent flag for `/kid`
 * @see ProductSize
 * @see BrandSizing
 */
data class StoreProductAdditionalInfo(
    val brand: String,
    val gender: String?,
    val sizes: Set<ProductSize>,
    val modelInfo: Map<String, Any>?,
    val fit: String?,
    val style: String?,
    val brandSizing: BrandSizing?,
    val itemMeasurements: Boolean? = null,
    val category: String? = null,
    val widthType: String? = null,
    val frontShape: String? = null,
    val sizetable: Any? = null,
    val sizingRegion: Any? = null,
    val noVisor: Any? = null,
    val clientSizeOrder: Any? = null,
    val fitAdjust: Any? = null,
    val hasItemMeasurements: Boolean = false,
)
