package dev.yidy.mikva.full.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.data.model.PlaceCategory

/**
 * Builds MapLibre style JSON and category-colored pin bitmaps.
 *
 * Uses Mapbox's Raster Styles API (`mapbox/streets-v12` 512px @2x tiles) over HTTPS so MapLibre
 * Native renders the exact same streets style as the website without Mapbox GL JS v2/v3 vector
 * style spec incompatibilities.
 */
object MapStyleBuilder {

    const val PIN_MIKVAH_WOMEN = "pin_mikvah_women"
    const val PIN_MIKVAH_MEN = "pin_mikvah_men"
    const val PIN_MIKVAH_BOTH = "pin_mikvah_both"
    const val PIN_MIKVAH_FAMILY = "pin_mikvah_family"
    const val PIN_MIKVAH_UNKNOWN = "pin_mikvah_unknown"
    const val PIN_SHUL = "pin_shul"
    const val PIN_FOOD_RESTAURANT = "pin_food_restaurant"
    const val PIN_FOOD_SHOP = "pin_food_shop"
    const val PIN_FOOD_SECTION = "pin_food_section"
    const val PIN_KEVER = "pin_kever"
    const val PIN_ORCHIM = "pin_orchim"

    private val FOOD_SHOP_TYPES = setOf("bakery", "butcher", "grocery")

    data class PinStyleSpec(
        val id: String,
        val fillColor: Int,
        val glyph: String,
    )

    val allPinSpecs: List<PinStyleSpec> = listOf(
        PinStyleSpec(PIN_MIKVAH_WOMEN, Color.parseColor("#DB2777"), "M"),
        PinStyleSpec(PIN_MIKVAH_MEN, Color.parseColor("#3B82F6"), "M"),
        PinStyleSpec(PIN_MIKVAH_BOTH, Color.parseColor("#8B5CF6"), "M"),
        PinStyleSpec(PIN_MIKVAH_FAMILY, Color.parseColor("#10B981"), "M"),
        PinStyleSpec(PIN_MIKVAH_UNKNOWN, Color.parseColor("#6366F1"), "M"),
        PinStyleSpec(PIN_SHUL, Color.parseColor("#4338CA"), "S"),
        PinStyleSpec(PIN_FOOD_RESTAURANT, Color.parseColor("#EA580C"), "F"),
        PinStyleSpec(PIN_FOOD_SHOP, Color.parseColor("#16A34A"), "F"),
        PinStyleSpec(PIN_FOOD_SECTION, Color.parseColor("#64748B"), "F"),
        PinStyleSpec(PIN_KEVER, Color.parseColor("#78716C"), "K"),
        PinStyleSpec(PIN_ORCHIM, Color.parseColor("#0F766E"), "H"),
    )

    fun mapboxStreetsRasterStyleJson(mapboxToken: String): String {
        val safeToken = mapboxToken.trim().replace("\"", "")
        val tileUrl =
            "https://api.mapbox.com/styles/v1/mapbox/streets-v12/tiles/512/{z}/{x}/{y}@2x?access_token=$safeToken"
        return """
            {
              "version": 8,
              "name": "Mapbox Streets",
              "sources": {
                "mapbox-streets": {
                  "type": "raster",
                  "tiles": ["$tileUrl"],
                  "tileSize": 512,
                  "attribution": "© Mapbox © OpenStreetMap"
                }
              },
              "layers": [
                {
                  "id": "mapbox-streets-layer",
                  "type": "raster",
                  "source": "mapbox-streets",
                  "minzoom": 0,
                  "maxzoom": 22
                }
              ]
            }
        """.trimIndent()
    }

    fun pinIconIdFor(place: Place, asMikvah: Boolean = false): String {
        if (asMikvah) return PIN_MIKVAH_MEN
        return when (place.placeCategory) {
            PlaceCategory.MIKVAH -> when (place.mikvahType) {
                "women_only" -> PIN_MIKVAH_WOMEN
                "men_only" -> PIN_MIKVAH_MEN
                "separate_hours" -> PIN_MIKVAH_BOTH
                "family" -> PIN_MIKVAH_FAMILY
                else -> PIN_MIKVAH_UNKNOWN
            }
            PlaceCategory.SHUL -> PIN_SHUL
            PlaceCategory.FOOD -> {
                val tags = place.kosherTags.orEmpty()
                val firstType = place.foodTypes.orEmpty().firstOrNull()
                when {
                    "kosher_section" in tags -> PIN_FOOD_SECTION
                    firstType in FOOD_SHOP_TYPES -> PIN_FOOD_SHOP
                    else -> PIN_FOOD_RESTAURANT
                }
            }
            PlaceCategory.KEVER -> PIN_KEVER
            PlaceCategory.HACHNASAT_ORCHIM -> PIN_ORCHIM
            null -> PIN_MIKVAH_UNKNOWN
        }
    }

    fun selectedIconId(baseId: String): String = "${baseId}_sel"

    fun createPinBitmap(spec: PinStyleSpec, selected: Boolean, density: Float): Bitmap {
        val baseDp = if (selected) 38f else 30f
        val widthPx = (baseDp * density).toInt().coerceAtLeast(28)
        val heightPx = ((baseDp * 1.25f) * density).toInt().coerceAtLeast(34)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = widthPx / 2f
        val radius = (baseDp * 0.42f) * density
        val cy = radius + 2f * density

        // Pin pointer triangle below the circle
        val tipY = heightPx - 2f * density
        val pointer = Path().apply {
            moveTo(cx - radius * 0.58f, cy + radius * 0.52f)
            lineTo(cx, tipY)
            lineTo(cx + radius * 0.58f, cy + radius * 0.52f)
            close()
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (selected) Color.parseColor("#111827") else Color.WHITE
            style = Paint.Style.FILL
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.fillColor
            style = Paint.Style.FILL
        }

        // White/dark outer pin silhouette
        canvas.drawPath(pointer, borderPaint)
        canvas.drawCircle(cx, cy, radius + 2.2f * density, borderPaint)

        // Inner colored circle & pointer
        val innerPointer = Path().apply {
            moveTo(cx - radius * 0.46f, cy + radius * 0.48f)
            lineTo(cx, tipY - 2.2f * density)
            lineTo(cx + radius * 0.46f, cy + radius * 0.48f)
            close()
        }
        canvas.drawPath(innerPointer, fillPaint)
        canvas.drawCircle(cx, cy, radius, fillPaint)

        // Category glyph
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = radius * 1.12f
            isFakeBoldText = true
        }
        val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(spec.glyph, cx, textY, textPaint)

        return bitmap
    }
}
