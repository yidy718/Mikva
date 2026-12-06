package dev.yidy.mikva.car

import androidx.annotation.DrawableRes
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.Template
import androidx.core.graphics.drawable.IconCompat
import dev.yidy.mikva.R
import dev.yidy.mikva.data.MikvaRepository
import dev.yidy.mikva.data.format.PlaceFormatter
import dev.yidy.mikva.data.model.PlaceCategory
import dev.yidy.mikva.location.DeviceLocationProvider
import java.util.Locale

/**
 * Android Auto home screen: a row/grid of the 5 Mikva place kinds
 * (Mikvah, Shul, Food, Kevarim, Orchim) plus a Search action.
 */
class CarHomeScreen(
    carContext: CarContext,
    private val repository: MikvaRepository,
    private val locationProvider: DeviceLocationProvider,
) : Screen(carContext) {

    private fun isHebrew(): Boolean = Locale.getDefault().language in setOf("he", "iw")

    override fun onGetTemplate(): Template {
        val he = isHebrew()
        val listBuilder = ItemList.Builder()

        val items = listOf(
            CategoryTile(PlaceCategory.MIKVAH, R.drawable.ic_car_mikvah, CarColor.BLUE),
            CategoryTile(PlaceCategory.SHUL, R.drawable.ic_car_shul, CarColor.PRIMARY),
            CategoryTile(PlaceCategory.FOOD, R.drawable.ic_car_food, CarColor.GREEN),
            CategoryTile(PlaceCategory.KEVER, R.drawable.ic_car_kever, CarColor.SECONDARY),
            CategoryTile(PlaceCategory.HACHNASAT_ORCHIM, R.drawable.ic_car_orchim, CarColor.YELLOW),
        )

        for (tile in items) {
            val icon = CarIcon.Builder(
                IconCompat.createWithResource(carContext, tile.iconRes)
            ).setTint(tile.tint).build()

            listBuilder.addItem(
                GridItem.Builder()
                    .setTitle(PlaceFormatter.categoryShortLabel(tile.category, he))
                    .setImage(icon, GridItem.IMAGE_TYPE_ICON)
                    .setOnClickListener {
                        screenManager.push(
                            CarNearbyScreen(
                                carContext = carContext,
                                repository = repository,
                                locationProvider = locationProvider,
                                category = tile.category,
                            )
                        )
                    }
                    .build()
            )
        }

        val searchIcon = CarIcon.Builder(
            IconCompat.createWithResource(carContext, R.drawable.ic_car_search)
        ).build()

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(searchIcon)
                    .setTitle(if (he) "חיפוש" else "Search")
                    .setOnClickListener {
                        screenManager.push(
                            CarSearchScreen(
                                carContext = carContext,
                                repository = repository,
                            )
                        )
                    }
                    .build()
            )
            .build()

        return GridTemplate.Builder()
            .setHeaderAction(Action.APP_ICON)
            .setTitle(carContext.getString(R.string.app_name))
            .setActionStrip(actionStrip)
            .setSingleList(listBuilder.build())
            .build()
    }

    private data class CategoryTile(
        val category: PlaceCategory,
        @DrawableRes val iconRes: Int,
        val tint: CarColor,
    )
}
