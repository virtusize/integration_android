package com.virtusize.android.data.parsers

import android.os.Build
import com.google.common.truth.Truth.assertThat
import com.virtusize.android.data.remote.BrandSizing
import com.virtusize.android.fixtures.TestFixtures
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.Q])
class StoreProductAdditionalInfoJsonParserTest {
    @Test
    fun parse_validJsonData_shouldReturnExpectedStoreProductAdditionalInfo() {
        val actualAdditionalInfo =
            StoreProductAdditionalInfoJsonParser().parse(
                ADDITIONAL_INFO_JSON_DATA,
            )

        assertThat(actualAdditionalInfo?.brand).isEqualTo("Virtusize")
        assertThat(actualAdditionalInfo?.sizes?.size).isEqualTo(0)
        assertThat(actualAdditionalInfo?.modelInfo).isEqualTo(mutableMapOf<String, Any>())
        assertThat(actualAdditionalInfo?.fit).isEqualTo("wide")
        assertThat(actualAdditionalInfo?.style).isEqualTo("regular")
        assertThat(actualAdditionalInfo?.brandSizing).isEqualTo(
            BrandSizing(
                "true",
                true,
            ),
        )
    }

    @Test
    fun parse_shoeFieldsInCamelOrSnakeCase() {
        val camel =
            StoreProductAdditionalInfoJsonParser().parse(
                JSONObject("""{"brand":"adidas","fit":"regular","category":"sneakers","widthType":"wide","frontShape":"round"}"""),
            )
        assertThat(camel?.category).isEqualTo("sneakers")
        assertThat(camel?.widthType).isEqualTo("wide")
        assertThat(camel?.frontShape).isEqualTo("round")

        val snake =
            StoreProductAdditionalInfoJsonParser().parse(
                JSONObject("""{"brand":"adidas","fit":"regular","category":"sneakers","width_type":"wide","front_shape":"round"}"""),
            )
        assertThat(snake?.widthType).isEqualTo("wide")
        assertThat(snake?.frontShape).isEqualTo("round")
    }

    @Test
    fun parse_optionalShoeFieldsKeepsEmptyStringsButDoesNotCoerceOtherTypes() {
        val parser = StoreProductAdditionalInfoJsonParser()
        val emptyFields =
            parser.parse(JSONObject("""{"category":"","widthType":"","width_type":"wide","front_shape":""}"""))!!
        assertThat(emptyFields.category).isEmpty()
        assertThat(emptyFields.widthType).isEmpty()
        assertThat(emptyFields.frontShape).isEmpty()

        val invalid = parser.parse(JSONObject("""{"category":42,"width_type":false,"frontShape":null}"""))!!
        assertThat(invalid.category).isNull()
        assertThat(invalid.widthType).isNull()
        assertThat(invalid.frontShape).isNull()
    }

    @Test
    fun parse_itemMeasurementsAliasKeepsFlagPresenceAndCamelCasePrecedence() {
        val parser = StoreProductAdditionalInfoJsonParser()
        val alias = parser.parse(JSONObject("""{"item_measurements":false}"""))!!
        assertThat(alias.itemMeasurements).isFalse()
        assertThat(alias.hasItemMeasurements).isTrue()

        val camel = parser.parse(JSONObject("""{"itemMeasurements":null,"item_measurements":true}"""))!!
        assertThat(camel.itemMeasurements).isNull()
        assertThat(camel.hasItemMeasurements).isTrue()
        assertThat(parser.parse(JSONObject("""{"category":""}"""))!!.hasItemMeasurements).isFalse()
    }

    @Test
    fun parse_recommendationMetadataWithoutFit_preservesChartOrderAndJsonTypes() {
        val info =
            StoreProductAdditionalInfoJsonParser().parse(
                JSONObject(
                    """
                    {
                      "sizes": {"J/XS":{"hipWidth":315,"frontRise":220},"M":{},"S":{}},
                      "itemMeasurements": null,
                      "sizetable": {"regions":["jp",2]},
                      "sizingRegion": "JP",
                      "noVisor": true,
                      "clientSizeOrder": ["M","J/XS","S"],
                      "fitAdjust": 1.5
                    }
                    """.trimIndent(),
                ),
            )!!
        assertThat(info.fit).isEmpty()
        assertThat(info.sizes.map { it.name }).containsExactly("J/XS", "M", "S").inOrder()
        assertThat(info.sizes.first().measurements.map { it.name }).containsExactly("hipWidth", "frontRise").inOrder()
        assertThat(info.itemMeasurements).isNull()
        assertThat(info.hasItemMeasurements).isTrue()
        assertThat((info.sizetable as JSONObject).getJSONArray("regions").getInt(1)).isEqualTo(2)
        assertThat(info.sizingRegion).isEqualTo("JP")
        assertThat(info.noVisor).isEqualTo(true)
        val order = info.clientSizeOrder as JSONArray
        assertThat(List(order.length(), order::getString)).containsExactly("M", "J/XS", "S").inOrder()
        assertThat(info.fitAdjust).isEqualTo(1.5)
        val flag = StoreProductAdditionalInfoJsonParser().parse(JSONObject("""{"itemMeasurements":false}"""))
        assertThat(flag?.itemMeasurements).isFalse()
    }

    @Test
    fun parse_emptyJsonData_shouldReturnNull() {
        val actualAdditionalInfo =
            StoreProductAdditionalInfoJsonParser().parse(TestFixtures.EMPTY_JSON_DATA)
        assertThat(actualAdditionalInfo).isNull()
    }

    companion object {
        private val ADDITIONAL_INFO_JSON_DATA =
            JSONObject(
                """
                {
                    "brand":"Virtusize",
                    "gender":"null",
                    "sizes":{},
                    "modelInfo":{},
                    "type":"wide",
                    "style":"regular",
                    "fit":"wide",
                    "brandSizing":{
                        "compare":"true",
                        "itemBrand":true
                    }
                }
                """.trimIndent(),
            )
    }
}
