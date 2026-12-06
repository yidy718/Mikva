package dev.yidy.mikva.full.data

import dev.yidy.mikva.data.model.ExternalPhoto
import dev.yidy.mikva.data.model.Place
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CommunityLink(
    val id: String,
    val name: String,
    val url: String,
    val kind: String = "other", // whatsapp | telegram | facebook | website | other
    @SerialName("area_name") val areaName: String? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    @SerialName("radius_km") val radiusKm: Double = 0.0,
    val note: String? = null,
)

@Serializable
data class LinksNearRequest(
    @SerialName("p_lat") val lat: Double,
    @SerialName("p_lng") val lng: Double,
)

@Serializable
data class PlacePhotoRow(
    val id: String,
    val photos: List<String>? = null,
    @SerialName("external_photo") val externalPhoto: ExternalPhoto? = null,
)

data class PlacePhotoItem(
    val url: String,
    val credit: String? = null,
    val creditLink: String? = null,
    val isExternal: Boolean = false,
)

object PlacePhotosHelper {
    fun photoItems(place: Place): List<PlacePhotoItem> {
        val result = mutableListOf<PlacePhotoItem>()
        val seen = mutableSetOf<String>()

        for (raw in place.photos.orEmpty()) {
            val url = raw.trim()
            if (url.startsWith("https://") && seen.add(url)) {
                result.add(PlacePhotoItem(url = url, isExternal = false))
            }
        }

        val ext = place.externalPhoto
        val extUrl = ext?.url?.trim().orEmpty()
        if (extUrl.startsWith("https://") && seen.add(extUrl)) {
            result.add(
                PlacePhotoItem(
                    url = extUrl,
                    credit = ext?.credit?.trim()?.takeIf { it.isNotEmpty() } ?: "External photo",
                    creditLink = ext?.link?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
                    isExternal = true,
                )
            )
        }
        return result
    }

    fun primaryPhotoUrl(place: Place): String? {
        return photoItems(place).firstOrNull()?.url
    }

    fun primaryPhotoUrl(row: PlacePhotoRow): String? {
        val own = row.photos.orEmpty().map { it.trim() }.firstOrNull { it.startsWith("https://") }
        if (own != null) return own
        val ext = row.externalPhoto?.url?.trim().orEmpty()
        return ext.takeIf { it.startsWith("https://") }
    }
}
