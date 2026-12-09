package com.disastermesh.a.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.disastermesh.a.sos.SosBeacon

/**
 * Always-visible SOS control. Reads the last known location only if the
 * fine-location permission is already granted; otherwise starts the beacon
 * with `null` location rather than blocking on a permission prompt here
 * (the plan leaves permission requesting to the hosting Activity).
 *
 * Takes `context` as a plain parameter rather than reading
 * `LocalContext.current`: this module compiles against the JVM/desktop
 * variant of Compose (no AGP here, see build.gradle.kts), which doesn't
 * carry the Android-specific `LocalContext` composition local.
 */
@Composable
fun SosButton(context: Context, sosBeacon: SosBeacon) {
    Button(
        onClick = { sosBeacon.start(lastKnownLocationOrNull(context)) },
        colors = ButtonDefaults.buttonColors(backgroundColor = Color(0xFFD32F2F)),
    ) {
        Text("SOS")
    }
}

private fun lastKnownLocationOrNull(context: Context): Pair<Double, Double>? {
    val granted = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    for (provider in locationManager.getProviders(true)) {
        val location = locationManager.getLastKnownLocation(provider) ?: continue
        return location.latitude to location.longitude
    }
    return null
}
