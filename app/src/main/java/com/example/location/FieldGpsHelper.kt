package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat

data class GpsFix(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double? = null,
    val accuracyM: Float? = null,
    val provider: String = ""
)

object FieldGpsHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentGpsFix(
        context: Context,
        onResult: (GpsFix?, String?) -> Unit
    ) {
        if (!hasLocationPermission(context)) {
            onResult(null, "دسترسی موقعیت مکانی (GPS) داده نشده است.")
            return
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null) {
            onResult(null, "سرویس مکان‌یاب در این دستگاه در دسترس نیست.")
            return
        }

        val provider = when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) -> LocationManager.PASSIVE_PROVIDER
            else -> null
        }

        val lastKnown: Location? = runCatching {
            val candidates = listOfNotNull(
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER),
                lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER),
                lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
            )
            candidates.maxByOrNull { it.time }
        }.getOrNull()

        if (lastKnown != null) {
            onResult(lastKnown.toFix(), null)
        }

        if (provider == null) {
            if (lastKnown == null) {
                onResult(null, "مکان‌یاب (GPS) گوشی خاموش است؛ لطفاً GPS را روشن کنید یا مختصات را دستی وارد نمایید.")
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cancelSignal = CancellationSignal()
            runCatching {
                lm.getCurrentLocation(provider, cancelSignal, ContextCompat.getMainExecutor(context)) { loc ->
                    if (loc != null) {
                        onResult(loc.toFix(), null)
                    } else if (lastKnown == null) {
                        onResult(null, "سیگنال GPS دریافت نشد؛ در فضای باز مجدد تلاش کنید یا مختصات را دستی وارد کنید.")
                    }
                }
            }.onFailure {
                if (lastKnown == null) {
                    onResult(null, "خطا در دریافت مختصات GPS.")
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                lm.requestSingleUpdate(
                    provider,
                    object : LocationListener {
                        override fun onLocationChanged(location: Location) {
                            onResult(location.toFix(), null)
                        }
                        override fun onProviderEnabled(provider: String) = Unit
                        override fun onProviderDisabled(provider: String) = Unit
                    },
                    Looper.getMainLooper()
                )
            }.onFailure {
                if (lastKnown == null) {
                    onResult(null, "خطا در دریافت مختصات GPS.")
                }
            }
        }
    }

    private fun Location.toFix(): GpsFix = GpsFix(
        lat = latitude,
        lon = longitude,
        altitudeM = if (hasAltitude()) altitude else null,
        accuracyM = if (hasAccuracy()) accuracy else null,
        provider = provider ?: ""
    )
}
