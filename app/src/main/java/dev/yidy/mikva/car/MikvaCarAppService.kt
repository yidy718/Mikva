package dev.yidy.mikva.car

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import dev.yidy.mikva.BuildConfig
import dev.yidy.mikva.MikvaApplication
import dev.yidy.mikva.location.AndroidLocationProvider

class MikvaCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return if (BuildConfig.DEBUG) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }
    }

    override fun onCreateSession(): Session = MikvaCarSession()
}

class MikvaCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        val app = carContext.applicationContext as MikvaApplication
        val locationProvider = AndroidLocationProvider(carContext)
        return CarHomeScreen(
            carContext = carContext,
            repository = app.repository,
            locationProvider = locationProvider,
        )
    }
}
